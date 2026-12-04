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
                displayPath(history),
                history.isEncrypted(),
                history.getChecksum(),
                history.getSchemaVersion(),
                history.getStartedAt(),
                history.getCompletedAt(),
                history.getErrorSummary());
    }

    private static String displayPath(BackupHistory history) {
        if (history.getOperation() != co.ranikstore.backup.domain.BackupOperation.LOCAL) {
            return null;
        }
        String path = history.getPath();
        if (path == null || path.isBlank()) return null;
        String normalized = path.replace('\\', '/');
        int separator = normalized.lastIndexOf('/');
        return separator < 0 ? normalized : path;
    }
}
