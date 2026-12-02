package co.ranikstore.backup.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PrepareRestoreRequest(
        @NotBlank
                @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                String importId,
        @NotBlank @Size(min = 12, max = 256) String password,
        @NotBlank @Size(max = 2000) String sourcePath) {
}
