package co.ranikstore.orders.api.dto.response;

import co.ranikstore.orders.persistence.OrderItem;
import java.time.Instant;

public record OrderItemResponse(
        String id,
        String variantId,
        int lineNumber,
        String productNameSnapshot,
        String skuSnapshot,
        int presentationGrams,
        String grindMode,
        int quantity,
        Long unitPriceCop,
        Long lineTotalCop,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderItemResponse from(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getVariant().getId(),
                item.getLineNumber(),
                item.getProductNameSnapshot(),
                item.getSkuSnapshot(),
                item.getPresentationGrams(),
                item.getGrindMode().name(),
                item.getQuantity(),
                item.getUnitPriceCop(),
                item.getLineTotalCop(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
