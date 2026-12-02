package co.ranikstore.backup.api.dto;

import java.util.List;

public record BackupHistoryPageResponse(
        BackupHistoryResponse lastAutomatic,
        List<BackupHistoryResponse> history) {
}
