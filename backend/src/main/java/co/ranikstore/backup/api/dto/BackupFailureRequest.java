package co.ranikstore.backup.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BackupFailureRequest(@NotBlank @Size(max = 1000) String reason) {
}
