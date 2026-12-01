package co.ranikstore.inventory.api.dto.response;

import co.ranikstore.inventory.persistence.Inventory;
import co.ranikstore.inventory.service.InventoryService.InventoryAvailability;
import java.time.Instant;

public record InventoryResponse(
        String variantId,
        String sku,
        String productId,
        String productName,
        Integer quantityOnHand,
        long quantityReserved,
        long quantityAvailable,
        int minimumStock,
        boolean variantActive,
        Instant updatedAt) {

    public static InventoryResponse from(Inventory inventory, InventoryAvailability availability) {
        var variant = inventory.getVariant();
        return new InventoryResponse(
                variant.getId(),
                variant.getSku(),
                variant.getBaseProduct().getId(),
                variant.getBaseProduct().getName(),
                inventory.getQuantityOnHand(),
                availability.reserved(),
                availability.available(),
                variant.getMinimumStock(),
                variant.isActive(),
                inventory.getUpdatedAt());
    }
}
