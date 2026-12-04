package co.ranikstore.backup.api;

import co.ranikstore.backup.api.dto.BackupFailureRequest;
import co.ranikstore.backup.api.dto.BackupHistoryPageResponse;
import co.ranikstore.backup.api.dto.BackupHistoryResponse;
import co.ranikstore.backup.api.dto.CompleteBackupRequest;
import co.ranikstore.backup.api.dto.FailRestoreRequest;
import co.ranikstore.backup.api.dto.PrepareExportRequest;
import co.ranikstore.backup.api.dto.PrepareRestoreRequest;
import co.ranikstore.backup.api.dto.PrepareLocalRestoreRequest;
import co.ranikstore.backup.api.dto.PreparedBackupResponse;
import co.ranikstore.backup.service.BackupArchiveService;
import co.ranikstore.backup.service.BackupService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/backups")
public class BackupController {

    private final BackupService backups;
    private final BackupArchiveService archives;

    public BackupController(BackupService backups, BackupArchiveService archives) {
        this.backups = backups;
        this.archives = archives;
    }

    @GetMapping
    public BackupHistoryPageResponse history() {
        return backups.history();
    }

    @PostMapping("/local")
    public BackupHistoryResponse createLocal() {
        return backups.createManualLocalBackup();
    }

    @PostMapping("/automatic")
    public BackupHistoryResponse createAutomaticIfDue() {
        return backups.runAutomaticIfDue();
    }

    @PostMapping("/exports")
    public PreparedBackupResponse prepareExport(@Valid @RequestBody PrepareExportRequest request) {
        return backups.prepareExport(request.password());
    }

    @GetMapping(value = "/exports/{id}.rse", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<InputStreamResource> export(@PathVariable String id) {
        Path file = archives.exportFilePath(id);
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(file)) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ranik-backup.rse\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .contentLength(Files.size(file))
                    .body(new InputStreamResource(Files.newInputStream(file)));
        } catch (IOException exception) {
            throw new IllegalStateException("No fue posible leer la copia cifrada preparada.", exception);
        }
    }

    @PostMapping("/exports/{id}/complete")
    public BackupHistoryResponse completeExport(
            @PathVariable String id,
            @Valid @RequestBody CompleteBackupRequest request) {
        return backups.completeExport(id, request);
    }

    @PostMapping("/exports/{id}/failed")
    public void failExport(@PathVariable String id, @Valid @RequestBody BackupFailureRequest request) {
        backups.failExport(id, request.reason());
    }

    @PutMapping(value = "/imports/{id}.rse", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<Void> importArchive(@PathVariable String id, HttpServletRequest request)
            throws IOException {
        long savedBytes = backups.saveImportedArchive(id, request.getInputStream());
        return ResponseEntity.created(java.net.URI.create("/api/backups/imports/" + id + ".rse"))
                .header("X-Ranik-Bytes-Received", Long.toString(savedBytes))
                .build();
    }

    @PostMapping("/imports/prepare")
    public PreparedBackupResponse prepareRestore(@Valid @RequestBody PrepareRestoreRequest request) {
        return backups.prepareRestore(request.importId(), request.password(), request.sourcePath());
    }

    @PostMapping("/local-restores/prepare")
    public PreparedBackupResponse prepareLocalRestore(@Valid @RequestBody PrepareLocalRestoreRequest request) {
        return backups.prepareLocalRestore(request.operationId());
    }

    @PostMapping("/restores/{id}/complete")
    public BackupHistoryResponse completeRestore(
            @PathVariable String id,
            @Valid @RequestBody CompleteBackupRequest request) {
        return backups.completeRestore(id, request);
    }

    @PostMapping("/restores/{id}/failed")
    public BackupHistoryResponse failRestore(
            @PathVariable String id,
            @Valid @RequestBody FailRestoreRequest request) {
        return backups.failRestore(id, request.completion(), request.reason());
    }
}
