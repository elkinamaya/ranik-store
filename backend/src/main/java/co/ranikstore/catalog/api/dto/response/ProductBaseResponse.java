package co.ranikstore.catalog.api.dto.response;

import co.ranikstore.catalog.persistence.ProductBase;
import java.time.Instant;

public record ProductBaseResponse(
        String id,
        String categoryId,
        String name,
        String description,
        String origin,
        String region,
        String variety,
        String process,
        String flavorNotes,
        String roastProfile,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static ProductBaseResponse from(ProductBase product) {
        return new ProductBaseResponse(
                product.getId(),
                product.getCategory().getId(),
                product.getName(),
                product.getDescription(),
                product.getOrigin(),
                product.getRegion(),
                product.getVariety(),
                product.getProcess(),
                product.getFlavorNotes(),
                product.getRoastProfile(),
                product.isActive(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }
}
