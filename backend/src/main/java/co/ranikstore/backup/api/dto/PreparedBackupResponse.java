package co.ranikstore.backup.api.dto;

import java.time.Instant;

public record PreparedBackupResponse(
        String operationId,
        String schemaVersion,
        String checksum,
        Instant startedAt,
        boolean safetyBackupCreated) {
}
