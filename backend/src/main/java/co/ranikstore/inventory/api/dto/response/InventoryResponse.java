package co.ranikstore.inventory.api.dto.response;

import co.ranikstore.inventory.persistence.Inventory;
import java.time.Instant;

public record InventoryResponse(
        String variantId,
        String sku,
        String productId,
        String productName,
        Integer quantityOnHand,
        int minimumStock,
        Instant updatedAt) {

    public static InventoryResponse from(Inventory inventory) {
        var variant = inventory.getVariant();
        return new InventoryResponse(
                variant.getId(),
                variant.getSku(),
                variant.getBaseProduct().getId(),
                variant.getBaseProduct().getName(),
                inventory.getQuantityOnHand(),
                variant.getMinimumStock(),
                inventory.getUpdatedAt());
    }
}
