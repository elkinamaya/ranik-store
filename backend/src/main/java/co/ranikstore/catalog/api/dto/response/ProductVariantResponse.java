package co.ranikstore.catalog.api.dto.response;

import co.ranikstore.catalog.persistence.ProductVariant;
import java.time.Instant;

public record ProductVariantResponse(
        String id,
        String productId,
        String sku,
        int presentationGrams,
        ProductVariant.GrindMode grindMode,
        Long priceCop,
        int minimumStock,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static ProductVariantResponse from(ProductVariant variant) {
        return new ProductVariantResponse(
                variant.getId(),
                variant.getBaseProduct().getId(),
                variant.getSku(),
                variant.getPresentationGrams(),
                variant.getGrindMode(),
                variant.getPriceCop(),
                variant.getMinimumStock(),
                variant.isActive(),
                variant.getCreatedAt(),
                variant.getUpdatedAt());
    }
}
