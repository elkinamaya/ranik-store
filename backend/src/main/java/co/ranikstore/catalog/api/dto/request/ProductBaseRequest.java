package co.ranikstore.catalog.api.dto.request;

import co.ranikstore.catalog.service.ProductBaseService.ProductBaseData;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ProductBaseRequest(
        @NotBlank
        @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        String categoryId,
        @NotBlank @Size(max = 160) String name,
        @Size(max = 2000) String description,
        @Size(max = 160) String origin,
        @Size(max = 160) String region,
        @Size(max = 160) String variety,
        @Size(max = 160) String process,
        @Size(max = 1000) String flavorNotes,
        @Size(max = 500) String roastProfile) {

    public ProductBaseData toServiceData() {
        return new ProductBaseData(name, description, origin, region, variety, process, flavorNotes, roastProfile);
    }
}
