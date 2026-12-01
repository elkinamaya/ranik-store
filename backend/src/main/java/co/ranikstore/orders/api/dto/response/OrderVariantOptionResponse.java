package co.ranikstore.orders.api.dto.response;

import co.ranikstore.catalog.persistence.ProductVariant;

public record OrderVariantOptionResponse(
        String variantId,
        String productName,
        String sku,
        int presentationGrams,
        String grindMode,
        Long priceCop,
        long quantityOnHand,
        long quantityReserved,
        long quantityAvailable) {

    public static OrderVariantOptionResponse from(
            ProductVariant variant, long physical, long reserved, long available) {
        return new OrderVariantOptionResponse(
                variant.getId(),
                variant.getBaseProduct().getName(),
                variant.getSku(),
                variant.getPresentationGrams(),
                variant.getGrindMode().name(),
                variant.getPriceCop(),
                physical,
                reserved,
                available);
    }
}
