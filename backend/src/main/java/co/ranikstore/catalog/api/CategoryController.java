package co.ranikstore.catalog.api;

import co.ranikstore.catalog.api.dto.request.CategoryRequest;
import co.ranikstore.catalog.api.dto.request.CategoryStatusRequest;
import co.ranikstore.catalog.api.dto.response.CategoryResponse;
import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.service.CategoryService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/catalog/categories")
public class CategoryController {

    private final CategoryService categories;

    public CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryRequest request) {
        ProductCategory category = categories.create(request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(category.getId())
                .toUri();
        return ResponseEntity.created(location).body(CategoryResponse.from(category));
    }

    @GetMapping
    public List<CategoryResponse> list() {
        return categories.list().stream().map(CategoryResponse::from).toList();
    }

    @GetMapping("/{id}")
    public CategoryResponse getById(@PathVariable String id) {
        return CategoryResponse.from(categories.getById(id));
    }

    @PutMapping("/{id}")
    public CategoryResponse update(@PathVariable String id, @Valid @RequestBody CategoryRequest request) {
        return CategoryResponse.from(categories.update(id, request.toServiceData()));
    }

    @PatchMapping("/{id}/status")
    public CategoryResponse setStatus(
            @PathVariable String id, @Valid @RequestBody CategoryStatusRequest request) {
        ProductCategory category = request.active() ? categories.activate(id) : categories.deactivate(id);
        return CategoryResponse.from(category);
    }
}
