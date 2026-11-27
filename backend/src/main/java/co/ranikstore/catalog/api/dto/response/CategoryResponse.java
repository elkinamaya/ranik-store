package co.ranikstore.catalog.api.dto.response;

import co.ranikstore.catalog.persistence.ProductCategory;
import java.time.Instant;

public record CategoryResponse(
        String id,
        String name,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static CategoryResponse from(ProductCategory category) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                category.isActive(),
                category.getCreatedAt(),
                category.getUpdatedAt());
    }
}
