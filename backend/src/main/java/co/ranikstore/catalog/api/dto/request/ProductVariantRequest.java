package co.ranikstore.catalog.api.dto.request;

import co.ranikstore.catalog.service.ProductVariantService.ProductVariantData;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ProductVariantRequest(
        @NotBlank @Size(max = 40) String sku,
        @NotNull @Positive Integer presentationGrams,
        @NotBlank @Pattern(regexp = "GROUND|WHOLE_BEAN") String grindMode,
        @NotNull @PositiveOrZero Long priceCop,
        @NotNull @PositiveOrZero Integer minimumStock) {

    public ProductVariantData toServiceData() {
        return new ProductVariantData(sku, presentationGrams, grindMode, priceCop, minimumStock);
    }
}
