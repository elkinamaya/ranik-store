package co.ranikstore.backup.service;

import co.ranikstore.backup.api.dto.BackupHistoryPageResponse;
import co.ranikstore.backup.api.dto.BackupHistoryResponse;
import co.ranikstore.backup.api.dto.CompleteBackupRequest;
import co.ranikstore.backup.api.dto.PreparedBackupResponse;
import co.ranikstore.backup.domain.BackupOperation;
import co.ranikstore.backup.domain.BackupStatus;
import co.ranikstore.backup.domain.BackupTriggerType;
import co.ranikstore.backup.persistence.BackupHistory;
import co.ranikstore.backup.persistence.BackupHistoryRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class BackupService {

    private static final Logger logger = LoggerFactory.getLogger(BackupService.class);
    private static final int HISTORY_LIMIT = 100;
    private static final int AUTOMATIC_RETENTION = 7;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(BUSINESS_ZONE);
    private static final String PENDING_EXPORT_PATH = "Exportación cifrada en preparación";

    private final BackupArchiveService archives;
    private final BackupHistoryRepository history;

    public BackupService(BackupArchiveService archives, BackupHistoryRepository history) {
        this.archives = archives;
        this.history = history;
    }

    public BackupHistoryPageResponse history() {
        BackupHistory lastAutomatic = history
                .findFirstByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
                        BackupOperation.LOCAL, BackupTriggerType.AUTOMATIC, BackupStatus.SUCCESS)
                .orElse(null);
        List<BackupHistoryResponse> entries = history
                .findAllByOrderByStartedAtDesc(PageRequest.of(0, HISTORY_LIMIT))
                .stream()
                .map(BackupHistoryResponse::from)
                .toList();
        return new BackupHistoryPageResponse(
                lastAutomatic == null ? null : BackupHistoryResponse.from(lastAutomatic), entries);
    }

    public synchronized BackupHistoryResponse createManualLocalBackup() {
        return createLocalBackup(BackupTriggerType.MANUAL, false);
    }

    public long saveImportedArchive(String id, InputStream input) {
        return archives.saveImportedFile(id, input);
    }

    public synchronized BackupHistoryResponse runAutomaticIfDue() {
        Path root = archives.backupDirectory();
        try {
            Files.createDirectories(root);
            Path lockPath = root.resolve(".automatic-backup.lock");
            try (FileChannel channel = FileChannel.open(
                            lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    FileLock ignored = channel.lock()) {
                BackupHistory lastSuccessful = history
                        .findFirstByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
                                BackupOperation.LOCAL, BackupTriggerType.AUTOMATIC, BackupStatus.SUCCESS)
                        .orElse(null);
                LocalDate today = LocalDate.now(BUSINESS_ZONE);
                if (lastSuccessful != null
                        && lastSuccessful.getCompletedAt() != null
                        && today.equals(lastSuccessful.getCompletedAt().atZone(BUSINESS_ZONE).toLocalDate())
                        && isUsableLocalBackup(lastSuccessful)) {
                    return BackupHistoryResponse.from(lastSuccessful);
                }
                return createLocalBackup(BackupTriggerType.AUTOMATIC, false);
            }
        } catch (IOException exception) {
            throw new BackupException("No fue posible asegurar una copia automática diaria.", exception);
        }
    }

    public PreparedBackupResponse prepareExport(String password) {
        archives.validatePassword(password);
        String id = UUID.randomUUID().toString();
        String schemaVersion = archives.currentSchemaVersion();
        Instant startedAt = Instant.now();
        Path root = archives.backupDirectory();
        Path plaintext = root.resolve("work-export-" + id + ".zip");
        Path encrypted = archives.exportFile(id);
        BackupHistory entry = new BackupHistory(
                id,
                BackupOperation.EXPORT,
                BackupTriggerType.MANUAL,
                BackupStatus.IN_PROGRESS,
                PENDING_EXPORT_PATH,
                true,
                schemaVersion,
                startedAt);
        try {
            Files.createDirectories(encrypted.getParent());
            archives.createLocalArchive(plaintext);
            String checksum = archives.encryptArchive(plaintext, encrypted, password);
            entry.markPrepared(checksum);
            history.saveAndFlush(entry);
            return new PreparedBackupResponse(id, schemaVersion, checksum, startedAt, false);
        } catch (Exception exception) {
            deleteFile(encrypted);
            deleteFile(plaintext);
            persistFailure(entry, exception, "No fue posible preparar la exportación cifrada.");
            throw asBackupException("No fue posible preparar la exportación cifrada.", exception);
        } finally {
            deleteFile(plaintext);
        }
    }

    public BackupHistoryResponse completeExport(String id, CompleteBackupRequest request) {
        requireId(id);
        BackupHistory entry = requireOperation(id, BackupOperation.EXPORT);
        if (entry.getStatus() != BackupStatus.IN_PROGRESS) {
            throw new BackupException("La exportación ya fue completada o no está disponible.");
        }
        if (!entry.getChecksum().equals(request.checksum())
                || !entry.getSchemaVersion().equals(request.schemaVersion())) {
            throw new BackupException("El archivo exportado no coincide con la copia cifrada preparada.");
        }
        entry.updatePath(request.path().strip());
        entry.complete(BackupStatus.SUCCESS, request.checksum(), null, Instant.now());
        return BackupHistoryResponse.from(history.saveAndFlush(entry));
    }

    public void failExport(String id, String errorSummary) {
        requireId(id);
        BackupHistory entry = requireOperation(id, BackupOperation.EXPORT);
        if (entry.getStatus() == BackupStatus.IN_PROGRESS) {
            entry.complete(BackupStatus.FAILED, entry.getChecksum(), safeSummary(errorSummary), Instant.now());
            history.saveAndFlush(entry);
        }
        deleteFile(archives.exportFile(id));
    }

    public PreparedBackupResponse prepareRestore(String importId, String password, String sourcePath) {
        requireId(importId);
        archives.validatePassword(password);
        String id = UUID.randomUUID().toString();
        Instant startedAt = Instant.now();
        String currentSchemaVersion = archives.currentSchemaVersion();
        Path imported = archives.importedFile(importId);
        Path staging = archives.restoreStagingDirectory(id);
        BackupHistory entry = new BackupHistory(
                id,
                BackupOperation.RESTORE,
                BackupTriggerType.MANUAL,
                BackupStatus.IN_PROGRESS,
                sourcePath.strip(),
                true,
                currentSchemaVersion,
                startedAt);
        try {
            if (!Files.isRegularFile(imported, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(imported)) {
                throw new BackupException("No se encontró el archivo seleccionado para restaurar.");
            }
            BackupArchiveService.ValidatedBackup validated =
                    archives.decryptAndValidate(imported, password, staging);
            BackupHistoryResponse safetyBackup = createLocalBackup(BackupTriggerType.MANUAL, true);
            deleteFile(imported);
            entry = new BackupHistory(
                    id,
                    BackupOperation.RESTORE,
                    BackupTriggerType.MANUAL,
                    BackupStatus.IN_PROGRESS,
                    sourcePath.strip(),
                    true,
                    validated.manifest().schemaVersion(),
                    startedAt);
            entry = history.saveAndFlush(entry);
            return new PreparedBackupResponse(
                    id,
                    validated.manifest().schemaVersion(),
                    validated.checksum(),
                    startedAt,
                    safetyBackup.status().equals(BackupStatus.SUCCESS.name()));
        } catch (Exception exception) {
            entry.complete(BackupStatus.FAILED, null, safeSummary(exception.getMessage()), Instant.now());
            history.saveAndFlush(entry);
            deleteTree(staging);
            throw asBackupException("No fue posible preparar la restauración. Los datos actuales no se cambiaron.", exception);
        }
    }

    public PreparedBackupResponse prepareLocalRestore(String operationId) {
        requireId(operationId);
        BackupHistory entry = history.findById(operationId).orElseThrow(
                () -> new BackupException("No se encontró la copia local seleccionada."));
        if (entry.getOperation() != BackupOperation.LOCAL
                || entry.getStatus() != BackupStatus.SUCCESS
                || entry.getTriggerType() == null
                || entry.isEncrypted()) {
            throw new BackupException("La copia local seleccionada no está disponible para restaurar.");
        }
        String id = UUID.randomUUID().toString();
        Instant startedAt = Instant.now();
        Path source = Path.of(entry.getPath()).toAbsolutePath().normalize();
        Path staging = archives.restoreStagingDirectory(id);
        BackupHistory restore = new BackupHistory(
                id,
                BackupOperation.RESTORE,
                BackupTriggerType.MANUAL,
                BackupStatus.IN_PROGRESS,
                entry.getPath(),
                true,
                archives.currentSchemaVersion(),
                startedAt);
        try {
            if (!source.startsWith(archives.backupDirectory().toAbsolutePath().normalize())) {
                throw new BackupException("La copia seleccionada no pertenece a las copias locales de Ranik.");
            }
            BackupArchiveService.ValidatedBackup validated =
                    archives.validateLocalArchive(source, staging);
            BackupHistoryResponse safetyBackup = createLocalBackup(BackupTriggerType.MANUAL, true);
            restore = new BackupHistory(
                    id,
                    BackupOperation.RESTORE,
                    BackupTriggerType.MANUAL,
                    BackupStatus.IN_PROGRESS,
                    entry.getPath(),
                    true,
                    validated.manifest().schemaVersion(),
                    startedAt);
            restore = history.saveAndFlush(restore);
            return new PreparedBackupResponse(
                    id,
                    validated.manifest().schemaVersion(),
                    validated.checksum(),
                    startedAt,
                    safetyBackup.status().equals(BackupStatus.SUCCESS.name()));
        } catch (Exception exception) {
            restore.complete(BackupStatus.FAILED, null, safeSummary(exception.getMessage()), Instant.now());
            if (history.existsById(restore.getId())) history.saveAndFlush(restore);
            else history.saveAndFlush(restore);
            deleteTree(staging);
            throw asBackupException("No fue posible preparar la restauración local. Los datos actuales no se cambiaron.", exception);
        }
    }

    public BackupHistoryResponse completeRestore(String id, CompleteBackupRequest request) {
        requireId(id);
        BackupHistory entry = history.findById(id).orElseGet(() -> new BackupHistory(
                BackupOperation.RESTORE,
                BackupTriggerType.MANUAL,
                BackupStatus.IN_PROGRESS,
                request.path().strip(),
                true,
                request.schemaVersion(),
                request.startedAt() == null ? Instant.now() : request.startedAt()));
        if (entry.getOperation() != BackupOperation.RESTORE) {
            throw new BackupException("El identificador no corresponde a una restauración.");
        }
        entry.updatePath(request.path().strip());
        entry.complete(BackupStatus.SUCCESS, request.checksum(), null, Instant.now());
        BackupHistoryResponse result = BackupHistoryResponse.from(history.saveAndFlush(entry));
        cleanupRestore(id);
        return result;
    }

    public BackupHistoryResponse failRestore(String id, CompleteBackupRequest request, String reason) {
        requireId(id);
        BackupHistory entry = history.findById(id).orElseGet(() -> new BackupHistory(
                BackupOperation.RESTORE,
                BackupTriggerType.MANUAL,
                BackupStatus.IN_PROGRESS,
                request.path().strip(),
                true,
                request.schemaVersion(),
                request.startedAt() == null ? Instant.now() : request.startedAt()));
        if (entry.getOperation() != BackupOperation.RESTORE) {
            throw new BackupException("El identificador no corresponde a una restauración.");
        }
        entry.updatePath(request.path().strip());
        entry.complete(BackupStatus.FAILED, request.checksum(), safeSummary(reason), Instant.now());
        BackupHistoryResponse result = BackupHistoryResponse.from(history.saveAndFlush(entry));
        cleanupRestore(id);
        return result;
    }

    private BackupHistoryResponse createLocalBackup(BackupTriggerType triggerType, boolean preRestore) {
        String id = UUID.randomUUID().toString();
        Instant startedAt = Instant.now();
        String schemaVersion = archives.currentSchemaVersion();
        String prefix = preRestore
                ? "ranik-pre-restauracion-"
                : triggerType == BackupTriggerType.AUTOMATIC ? "ranik-automatico-" : "ranik-manual-";
        String fileName = prefix + FILE_TIME.format(startedAt) + "-" + id.substring(0, 8) + ".ranikbackup";
        Path localDirectory = archives.backupDirectory().resolve("local");
        Path destination = localDirectory.resolve(fileName);
        Path temporary = localDirectory.resolve("." + id + ".partial");
        try {
            Files.createDirectories(localDirectory);
            archives.createLocalArchive(temporary);
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            BackupHistory entry = new BackupHistory(
                    id,
                    BackupOperation.LOCAL, triggerType, BackupStatus.SUCCESS,
                    destination.toString(), false, schemaVersion, startedAt);
            entry.complete(BackupStatus.SUCCESS, archives.sha256(destination), null, Instant.now());
            entry = history.saveAndFlush(entry);
            if (triggerType == BackupTriggerType.AUTOMATIC) {
                try {
                    applyAutomaticRetention();
                } catch (RuntimeException exception) {
                    logger.error("La copia automática se creó, pero falló la política de retención.", exception);
                    entry.addWarning("La copia se creó, pero no fue posible completar la retención de siete copias.");
                    entry = history.saveAndFlush(entry);
                }
            }
            return BackupHistoryResponse.from(entry);
        } catch (Exception exception) {
            deleteFile(temporary);
            deleteFile(destination);
            if (history.existsById(id)) {
                throw asBackupException("No fue posible registrar la copia local.", exception);
            }
            BackupHistory failed = new BackupHistory(
                    id,
                    BackupOperation.LOCAL,
                    triggerType,
                    BackupStatus.FAILED,
                    destination.toString(),
                    false,
                    schemaVersion,
                    startedAt);
            failed.complete(BackupStatus.FAILED, null, safeSummary(exception.getMessage()), Instant.now());
            history.saveAndFlush(failed);
            throw asBackupException("No fue posible crear la copia local.", exception);
        }
    }

    void applyAutomaticRetention() {
        while (true) {
            List<BackupHistory> automaticBackups = history
                    .findAllByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
                            BackupOperation.LOCAL,
                            BackupTriggerType.AUTOMATIC,
                            BackupStatus.SUCCESS,
                            PageRequest.of(0, AUTOMATIC_RETENTION + 1));
            if (automaticBackups.size() <= AUTOMATIC_RETENTION) return;
            BackupHistory expired = automaticBackups.get(AUTOMATIC_RETENTION);
            Path file = Path.of(expired.getPath()).toAbsolutePath().normalize();
            Path localDirectory = archives.backupDirectory().resolve("local").toAbsolutePath().normalize();
            if (!localDirectory.equals(file.getParent()) || Files.isSymbolicLink(file)) {
                throw new BackupException("La ruta de una copia automática no pertenece al directorio local.");
            }
            try {
                Files.deleteIfExists(file);
                expired.complete(
                        BackupStatus.EXPIRED,
                        expired.getChecksum(),
                        "Eliminada por la política de retención de siete copias automáticas.",
                        Instant.now());
                history.saveAndFlush(expired);
            } catch (IOException exception) {
                logger.error("No se pudo aplicar la retención de copias automáticas: {}", file.getFileName(), exception);
                throw new BackupException("La copia se creó, pero no fue posible completar la retención automática.", exception);
            }
        }
    }

    private boolean isUsableLocalBackup(BackupHistory entry) {
        Path file = Path.of(entry.getPath()).toAbsolutePath().normalize();
        Path localDirectory = archives.backupDirectory().resolve("local").toAbsolutePath().normalize();
        if (!localDirectory.equals(file.getParent()) || Files.isSymbolicLink(file)
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        return entry.getChecksum() != null && entry.getChecksum().equals(archives.sha256(file));
    }

    private BackupHistory requireOperation(String id, BackupOperation operation) {
        BackupHistory entry = history.findById(id)
                .orElseThrow(() -> new BackupException("No se encontró la operación de copia solicitada."));
        if (entry.getOperation() != operation) {
            throw new BackupException("El identificador no corresponde al tipo de operación solicitado.");
        }
        return entry;
    }

    private void persistFailure(BackupHistory entry, Exception exception, String fallback) {
        try {
            entry.complete(BackupStatus.FAILED, entry.getChecksum(), safeSummary(exception.getMessage()), Instant.now());
            history.saveAndFlush(entry);
        } catch (RuntimeException historyFailure) {
            exception.addSuppressed(historyFailure);
            throw asBackupException(fallback, exception);
        }
    }

    private void cleanupRestore(String id) {
        deleteTree(archives.restoreStagingDirectory(id));
    }

    private static void deleteFile(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            throw new BackupException("No fue posible limpiar un archivo temporal de copia.", exception);
        }
    }

    private static void deleteTree(Path path) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(path)) {
            for (Path item : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(item);
            }
        } catch (IOException exception) {
            throw new BackupException("No fue posible limpiar el área temporal de restauración.", exception);
        }
    }

    private static String safeSummary(String message) {
        if (message == null || message.isBlank()) return "No fue posible completar la operación.";
        String clean = message.replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", " ").strip();
        return clean.length() <= 1000 ? clean : clean.substring(0, 1000);
    }

    private static BackupException asBackupException(String fallback, Exception exception) {
        return exception instanceof BackupException backupException
                ? backupException
                : new BackupException(fallback, exception);
    }

    private static void requireId(String id) {
        if (id == null || !id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BackupException("El identificador de copia no es válido.");
        }
    }
}
