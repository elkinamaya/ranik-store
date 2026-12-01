package co.ranikstore.inventory.api.dto.request;

import co.ranikstore.inventory.persistence.InventoryMovementType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InventoryMovementRequest(
        @NotNull InventoryMovementType type,
        @NotNull @Positive Integer quantity,
        @NotBlank @Size(max = 1000) String reason,
        @Size(max = 2000) String notes,
        @Size(max = 100) String referenceType,
        @Size(max = 36) String referenceId) {
}
