package co.ranikstore.backup.api.dto;

import co.ranikstore.backup.persistence.BackupHistory;
import java.time.Instant;

public record BackupHistoryResponse(
        String id,
        String operation,
        String triggerType,
        String status,
        String path,
        boolean encrypted,
        String checksum,
        String schemaVersion,
        Instant startedAt,
        Instant completedAt,
        String errorSummary) {

    public static BackupHistoryResponse from(BackupHistory history) {
        return new BackupHistoryResponse(
                history.getId(),
                history.getOperation().name(),
                history.getTriggerType().name(),
                history.getStatus().name(),
                displayName(history.getPath()),
                history.isEncrypted(),
                history.getChecksum(),
                history.getSchemaVersion(),
                history.getStartedAt(),
                history.getCompletedAt(),
                history.getErrorSummary());
    }

    private static String displayName(String path) {
        String normalized = path.replace('\\', '/');
        int separator = normalized.lastIndexOf('/');
        return separator < 0 ? normalized : normalized.substring(separator + 1);
    }
}
