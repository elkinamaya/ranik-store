package co.ranikstore.backup.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FailRestoreRequest(
        @Valid CompleteBackupRequest completion,
        @NotBlank @Size(max = 1000) String reason) {
}
