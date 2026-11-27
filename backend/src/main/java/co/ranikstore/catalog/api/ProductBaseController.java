package co.ranikstore.catalog.api;

import co.ranikstore.catalog.api.dto.request.ProductBaseRequest;
import co.ranikstore.catalog.api.dto.request.ProductBaseStatusRequest;
import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.catalog.api.dto.response.ProductBaseResponse;
import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.service.ProductBaseService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/catalog/products")
public class ProductBaseController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("name", "active", "createdAt", "updatedAt");

    private final ProductBaseService products;

    public ProductBaseController(ProductBaseService products) {
        this.products = products;
    }

    @PostMapping
    public ResponseEntity<ProductBaseResponse> create(@Valid @RequestBody ProductBaseRequest request) {
        ProductBase product = products.create(request.categoryId(), request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(product.getId())
                .toUri();
        return ResponseEntity.created(location).body(ProductBaseResponse.from(product));
    }

    @GetMapping
    public PageResponse<ProductBaseResponse> list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        Pageable pageable = CatalogPageRequest.create(page, size, sort, direction, ALLOWED_SORT_FIELDS);
        return PageResponse.from(products.search(name, categoryId, active, pageable), ProductBaseResponse::from);
    }

    @GetMapping("/{id}")
    public ProductBaseResponse getById(@PathVariable String id) {
        return ProductBaseResponse.from(products.getById(id));
    }

    @PutMapping("/{id}")
    public ProductBaseResponse update(
            @PathVariable String id, @Valid @RequestBody ProductBaseRequest request) {
        return ProductBaseResponse.from(products.update(id, request.categoryId(), request.toServiceData()));
    }

    @PatchMapping("/{id}/status")
    public ProductBaseResponse setStatus(
            @PathVariable String id, @Valid @RequestBody ProductBaseStatusRequest request) {
        ProductBase product = request.active() ? products.activate(id) : products.deactivate(id);
        return ProductBaseResponse.from(product);
    }
}
