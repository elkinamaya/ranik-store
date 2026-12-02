package co.ranikstore.backup.persistence;

import co.ranikstore.backup.domain.BackupOperation;
import co.ranikstore.backup.domain.BackupStatus;
import co.ranikstore.backup.domain.BackupTriggerType;
import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "backup_history")
public class BackupHistory {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BackupOperation operation;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 16)
    private BackupTriggerType triggerType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BackupStatus status;

    @Column(nullable = false, length = 2000)
    private String path;

    @Column(nullable = false)
    private boolean encrypted;

    @Column(length = 64)
    private String checksum;

    @Column(name = "schema_version", nullable = false, length = 32)
    private String schemaVersion;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "started_at", nullable = false, columnDefinition = "INTEGER")
    private Instant startedAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "completed_at", columnDefinition = "INTEGER")
    private Instant completedAt;

    @Column(name = "error_summary", length = 1000)
    private String errorSummary;

    protected BackupHistory() {
    }

    public BackupHistory(
            BackupOperation operation,
            BackupTriggerType triggerType,
            BackupStatus status,
            String path,
            boolean encrypted,
            String schemaVersion,
            Instant startedAt) {
        this(null, operation, triggerType, status, path, encrypted, schemaVersion, startedAt);
    }

    public BackupHistory(
            String id,
            BackupOperation operation,
            BackupTriggerType triggerType,
            BackupStatus status,
            String path,
            boolean encrypted,
            String schemaVersion,
            Instant startedAt) {
        this.id = id;
        this.operation = operation;
        this.triggerType = triggerType;
        this.status = status;
        this.path = path;
        this.encrypted = encrypted;
        this.schemaVersion = schemaVersion;
        this.startedAt = startedAt;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
    }

    public void complete(BackupStatus status, String checksum, String errorSummary, Instant completedAt) {
        if (status != BackupStatus.SUCCESS && status != BackupStatus.FAILED && status != BackupStatus.EXPIRED) {
            throw new IllegalArgumentException("Un estado final de copia no es válido.");
        }
        this.status = status;
        this.checksum = checksum;
        this.errorSummary = errorSummary;
        this.completedAt = completedAt;
    }

    public void updatePath(String path) {
        this.path = path;
    }

    public void markPrepared(String checksum) {
        if (status != BackupStatus.IN_PROGRESS) {
            throw new IllegalStateException("Solo una operación en curso puede marcarse como preparada.");
        }
        this.checksum = checksum;
    }

    public void addWarning(String warning) {
        this.errorSummary = warning;
    }

    public String getId() { return id; }
    public BackupOperation getOperation() { return operation; }
    public BackupTriggerType getTriggerType() { return triggerType; }
    public BackupStatus getStatus() { return status; }
    public String getPath() { return path; }
    public boolean isEncrypted() { return encrypted; }
    public String getChecksum() { return checksum; }
    public String getSchemaVersion() { return schemaVersion; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getErrorSummary() { return errorSummary; }
}
