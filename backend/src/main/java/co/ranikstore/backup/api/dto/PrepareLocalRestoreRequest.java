package co.ranikstore.backup.api.dto;

import jakarta.validation.constraints.Pattern;

public record PrepareLocalRestoreRequest(
        @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        String operationId) {
}
