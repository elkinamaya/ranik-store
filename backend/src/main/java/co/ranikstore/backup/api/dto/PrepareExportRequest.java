package co.ranikstore.backup.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PrepareExportRequest(
        @NotBlank @Size(min = 12, max = 256) String password) {
}
