package co.ranikstore.inventory.api.dto.response;

import co.ranikstore.inventory.persistence.InventoryMovement;
import co.ranikstore.inventory.persistence.InventoryMovementType;
import java.time.Instant;

public record InventoryMovementResponse(
        String id,
        String variantId,
        InventoryMovementType type,
        Integer quantity,
        Instant occurredAt,
        String reason,
        String notes,
        String referenceType,
        String referenceId,
        Integer balanceAfter,
        Instant createdAt) {

    public static InventoryMovementResponse from(InventoryMovement movement) {
        return new InventoryMovementResponse(
                movement.getId(),
                movement.getVariant().getId(),
                movement.getType(),
                movement.getQuantity(),
                movement.getOccurredAt(),
                movement.getReason(),
                movement.getNotes(),
                movement.getReferenceType(),
                movement.getReferenceId(),
                movement.getBalanceAfter(),
                movement.getCreatedAt());
    }
}
