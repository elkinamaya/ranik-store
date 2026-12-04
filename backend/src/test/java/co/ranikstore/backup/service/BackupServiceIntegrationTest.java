package co.ranikstore.backup.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import co.ranikstore.backup.api.dto.BackupHistoryResponse;
import co.ranikstore.backup.api.dto.CompleteBackupRequest;
import co.ranikstore.backup.api.dto.PreparedBackupResponse;
import co.ranikstore.backup.domain.BackupOperation;
import co.ranikstore.backup.domain.BackupStatus;
import co.ranikstore.backup.domain.BackupTriggerType;
import co.ranikstore.backup.persistence.BackupHistory;
import co.ranikstore.backup.persistence.BackupHistoryRepository;
import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class BackupServiceIntegrationTest {

    private static final String PASSWORD = "Ranik-Backup-Password-123!";

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsLocalAndEncryptedBackupsAndValidatesRestoreBeforeChangingLiveData() throws Exception {
        Path database = temporaryDirectory.resolve("ranik-store.db");
        Path media = temporaryDirectory.resolve("store-media");
        Path backupRoot = temporaryDirectory.resolve("backups");
        Path logo = media.resolve("store-logo/logo.png");
        Files.createDirectories(logo.getParent());
        Files.write(logo, new byte[] { (byte) 0x89, 0x50, 0x4e, 0x47 });

        try (ConfigurableApplicationContext context = startApplication(database, media, backupRoot)) {
            BackupService service = context.getBean(BackupService.class);
            BackupArchiveService archives = context.getBean(BackupArchiveService.class);
            BackupHistoryRepository history = context.getBean(BackupHistoryRepository.class);

            BackupHistoryResponse local = service.createManualLocalBackup();
            Path localFile = Path.of(history.findById(local.id()).orElseThrow().getPath());
            assertThat(local.status()).isEqualTo(BackupStatus.SUCCESS.name());
            assertThat(Files.isRegularFile(localFile)).isTrue();
            try (ZipFile zip = new ZipFile(localFile.toFile())) {
                assertThat(zip.getEntry("database/ranik-store.db")).isNotNull();
                assertThat(zip.getEntry("media/store-logo/logo.png")).isNotNull();
                assertThat(zip.getEntry("manifest.json")).isNotNull();
            }

            PreparedBackupResponse preparedExport = service.prepareExport(PASSWORD);
            Path encryptedFile = archives.exportFilePath(preparedExport.operationId());
            assertThat(Files.isRegularFile(encryptedFile)).isTrue();
            assertThat(history.findById(preparedExport.operationId()))
                    .get()
                    .extracting(entry -> entry.getStatus().name())
                    .isEqualTo(BackupStatus.IN_PROGRESS.name());
            BackupHistoryResponse exported = service.completeExport(
                    preparedExport.operationId(),
                    new CompleteBackupRequest(
                            "USB/ranik-store.rse",
                            preparedExport.checksum(),
                            preparedExport.schemaVersion(),
                            preparedExport.startedAt()));
            assertThat(exported.status()).isEqualTo(BackupStatus.SUCCESS.name());
            assertThat(exported.operation()).isEqualTo(BackupOperation.EXPORT.name());

            String importId = UUID.randomUUID().toString();
            try (InputStream input = Files.newInputStream(encryptedFile)) {
                service.saveImportedArchive(importId, input);
            }
            assertThatThrownBy(() -> service.prepareRestore(importId, "Incorrect-password-123!", "ranik-store.rse"))
                    .isInstanceOf(BackupException.class)
                    .hasMessageContaining("contraseña es incorrecta");

            PreparedBackupResponse preparedRestore =
                    service.prepareRestore(importId, PASSWORD, "ranik-store.rse");
            Path stagedContent = archives.restoreStagingDirectory(preparedRestore.operationId()).resolve("content");
            assertThat(Files.isRegularFile(stagedContent.resolve("database/ranik-store.db"))).isTrue();
            assertThat(Files.isRegularFile(stagedContent.resolve("media/store-logo/logo.png"))).isTrue();
            archives.validateDatabaseAndMedia(
                    stagedContent.resolve("database/ranik-store.db"),
                    stagedContent.resolve("media"),
                    preparedRestore.schemaVersion());
            assertThat(preparedRestore.safetyBackupCreated()).isTrue();
            BackupHistory safetyBackup = history.findAll().stream()
                    .filter(entry -> entry.getOperation() == BackupOperation.LOCAL
                            && entry.getPath().contains("ranik-pre-restauracion-"))
                    .findFirst()
                    .orElseThrow();
            assertThat(Files.isRegularFile(Path.of(safetyBackup.getPath()))).isTrue();
            assertThat(history.findById(preparedRestore.operationId()))
                    .get()
                    .extracting(entry -> entry.getStatus().name())
                    .isEqualTo(BackupStatus.IN_PROGRESS.name());

            BackupHistoryResponse restored = service.completeRestore(
                    preparedRestore.operationId(),
                    new CompleteBackupRequest(
                            "ranik-store.rse",
                            preparedRestore.checksum(),
                            preparedRestore.schemaVersion(),
                            preparedRestore.startedAt()));
            assertThat(restored.status()).isEqualTo(BackupStatus.SUCCESS.name());
            assertThat(Files.exists(archives.restoreStagingDirectory(preparedRestore.operationId()))).isFalse();
        }
    }

    @Test
    void rejectsWeakExportPasswordsAndAlteredEncryptedArchives() throws Exception {
        Path database = temporaryDirectory.resolve("ranik-store.db");
        Path media = temporaryDirectory.resolve("store-media");
        Path backupRoot = temporaryDirectory.resolve("backups");
        try (ConfigurableApplicationContext context = startApplication(database, media, backupRoot)) {
            BackupService service = context.getBean(BackupService.class);
            BackupArchiveService archives = context.getBean(BackupArchiveService.class);
            assertThatThrownBy(() -> service.prepareExport("short"))
                    .isInstanceOf(BackupException.class);

            PreparedBackupResponse prepared = service.prepareExport(PASSWORD);
            Path source = archives.exportFilePath(prepared.operationId());
            byte[] damaged = Files.readAllBytes(source);
            damaged[damaged.length - 1] ^= 0x01;
            Path damagedFile = temporaryDirectory.resolve("damaged.rse");
            Files.write(damagedFile, damaged);
            String importId = UUID.randomUUID().toString();
            try (InputStream input = Files.newInputStream(damagedFile)) {
                service.saveImportedArchive(importId, input);
            }

            assertThatThrownBy(() -> service.prepareRestore(importId, PASSWORD, "damaged.rse"))
                    .isInstanceOf(BackupException.class)
                    .hasMessageContaining("contraseña es incorrecta o el archivo fue alterado");
        }
    }

    @Test
    void preparesLocalRestoreFromSuccessfulHistoryAndRejectsMissingOrDamagedCopies() throws Exception {
        Path database = temporaryDirectory.resolve("ranik-store.db");
        Path media = temporaryDirectory.resolve("store-media");
        Path backupRoot = temporaryDirectory.resolve("backups");
        try (ConfigurableApplicationContext context = startApplication(database, media, backupRoot)) {
            BackupService service = context.getBean(BackupService.class);
            BackupHistoryRepository history = context.getBean(BackupHistoryRepository.class);

            BackupHistoryResponse local = service.createManualLocalBackup();
            PreparedBackupResponse prepared = service.prepareLocalRestore(local.id());
            assertThat(prepared.safetyBackupCreated()).isTrue();
            assertThat(prepared.schemaVersion()).isNotBlank();
            assertThat(history.findById(prepared.operationId())).isPresent();

            history.deleteById(local.id());
            assertThatThrownBy(() -> service.prepareLocalRestore(local.id()))
                    .isInstanceOf(BackupException.class)
                    .hasMessageContaining("No se encontró");

            BackupHistory damaged = new BackupHistory(
                    UUID.randomUUID().toString(),
                    BackupOperation.LOCAL,
                    BackupTriggerType.MANUAL,
                    BackupStatus.SUCCESS,
                    backupRoot.resolve("local").resolve("damaged.ranikbackup").toString(),
                    false,
                    "11",
                    Instant.now());
            damaged.complete(BackupStatus.SUCCESS, "0".repeat(64), null, Instant.now());
            Files.writeString(Path.of(damaged.getPath()), "not a zip backup");
            history.saveAndFlush(damaged);
            assertThatThrownBy(() -> service.prepareLocalRestore(damaged.getId()))
                    .isInstanceOf(BackupException.class)
                    .hasMessageContaining("dañado");
        }
    }

    @Test
    void retainsSevenAutomaticBackupsWithoutDeletingManualCopies() throws Exception {
        Path database = temporaryDirectory.resolve("ranik-store.db");
        Path media = temporaryDirectory.resolve("store-media");
        Path backupRoot = temporaryDirectory.resolve("backups");
        Path localDirectory = backupRoot.resolve("local");
        Files.createDirectories(localDirectory);

        try (ConfigurableApplicationContext context = startApplication(database, media, backupRoot)) {
            BackupService service = context.getBean(BackupService.class);
            BackupArchiveService archives = context.getBean(BackupArchiveService.class);
            BackupHistoryRepository history = context.getBean(BackupHistoryRepository.class);
            Path manualFile = localDirectory.resolve("manual.ranikbackup");
            Files.writeString(manualFile, "manual");
            BackupHistory manual = new BackupHistory(
                    UUID.randomUUID().toString(),
                    BackupOperation.LOCAL,
                    BackupTriggerType.MANUAL,
                    BackupStatus.SUCCESS,
                    manualFile.toString(),
                    false,
                    "11",
                    Instant.now().minus(Duration.ofDays(30)));
            manual.complete(BackupStatus.SUCCESS, archives.sha256(manualFile), null, Instant.now());
            history.saveAndFlush(manual);

            for (int index = 0; index < 9; index++) {
                Path automaticFile = localDirectory.resolve("automatic-" + index + ".ranikbackup");
                Files.writeString(automaticFile, "automatic-" + index);
                Instant completedAt = Instant.now().minus(Duration.ofDays(9 - index));
                BackupHistory automatic = new BackupHistory(
                        UUID.randomUUID().toString(),
                        BackupOperation.LOCAL,
                        BackupTriggerType.AUTOMATIC,
                        BackupStatus.SUCCESS,
                        automaticFile.toString(),
                        false,
                        "11",
                        completedAt.minusSeconds(1));
                automatic.complete(BackupStatus.SUCCESS, archives.sha256(automaticFile), null, completedAt);
                history.saveAndFlush(automatic);
            }

            service.applyAutomaticRetention();

            assertThat(history.findAllByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
                            BackupOperation.LOCAL,
                            BackupTriggerType.AUTOMATIC,
                            BackupStatus.SUCCESS,
                            org.springframework.data.domain.PageRequest.of(0, 20)))
                    .hasSize(7);
            assertThat(history.findAll())
                    .filteredOn(entry -> entry.getStatus() == BackupStatus.EXPIRED)
                    .hasSize(2);
            assertThat(Files.isRegularFile(manualFile)).isTrue();
            for (int index = 0; index < 2; index++) {
                assertThat(Files.exists(localDirectory.resolve("automatic-" + index + ".ranikbackup"))).isFalse();
            }
        }
    }

    private ConfigurableApplicationContext startApplication(Path database, Path media, Path backupRoot) {
        return new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + database,
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=1",
                        "ranik.store-profile.media-directory=" + media,
                        "ranik.backup.directory=" + backupRoot,
                        "spring.main.banner-mode=off")
                .run();
    }
}
