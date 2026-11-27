package co.ranikstore.catalog.api.dto.request;

import co.ranikstore.catalog.service.CategoryService.CategoryData;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description) {

    public CategoryData toServiceData() {
        return new CategoryData(name, description);
    }
}
