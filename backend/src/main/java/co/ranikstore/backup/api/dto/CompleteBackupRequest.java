package co.ranikstore.backup.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CompleteBackupRequest(
        @NotBlank @Size(max = 2000) String path,
        @NotBlank @Pattern(regexp = "[0-9a-f]{64}") String checksum,
        @NotBlank @Size(max = 32) String schemaVersion,
        Instant startedAt) {
}
