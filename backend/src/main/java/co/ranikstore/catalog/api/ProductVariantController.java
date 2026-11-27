package co.ranikstore.catalog.api;

import co.ranikstore.catalog.api.dto.request.ProductVariantRequest;
import co.ranikstore.catalog.api.dto.request.ProductVariantStatusRequest;
import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.catalog.api.dto.response.ProductVariantResponse;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.service.ProductVariantService;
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
@RequestMapping("/api/catalog")
public class ProductVariantController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "sku", "presentationGrams", "priceCop", "minimumStock", "active", "createdAt", "updatedAt");

    private final ProductVariantService variants;

    public ProductVariantController(ProductVariantService variants) {
        this.variants = variants;
    }

    @PostMapping("/products/{productId}/variants")
    public ResponseEntity<ProductVariantResponse> create(
            @PathVariable String productId,
            @Valid @RequestBody ProductVariantRequest request) {
        ProductVariant variant = variants.create(productId, request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/catalog/variants/{id}")
                .buildAndExpand(variant.getId())
                .toUri();
        return ResponseEntity.created(location).body(ProductVariantResponse.from(variant));
    }

    @GetMapping("/products/{productId}/variants")
    public PageResponse<ProductVariantResponse> listByProduct(
            @PathVariable String productId,
            @RequestParam(required = false) String sku,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "sku") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        Pageable pageable = CatalogPageRequest.create(page, size, sort, direction, ALLOWED_SORT_FIELDS);
        return PageResponse.from(
                variants.listByProduct(productId, sku, active, pageable), ProductVariantResponse::from);
    }

    @GetMapping("/variants/{id}")
    public ProductVariantResponse getById(@PathVariable String id) {
        return ProductVariantResponse.from(variants.getById(id));
    }

    @GetMapping("/variants/by-sku/{sku}")
    public ProductVariantResponse getBySku(@PathVariable String sku) {
        return ProductVariantResponse.from(variants.getBySku(sku));
    }

    @PutMapping("/variants/{id}")
    public ProductVariantResponse update(
            @PathVariable String id, @Valid @RequestBody ProductVariantRequest request) {
        return ProductVariantResponse.from(variants.update(id, request.toServiceData()));
    }

    @PatchMapping("/variants/{id}/status")
    public ProductVariantResponse setStatus(
            @PathVariable String id, @Valid @RequestBody ProductVariantStatusRequest request) {
        ProductVariant variant = request.active() ? variants.activate(id) : variants.deactivate(id);
        return ProductVariantResponse.from(variant);
    }
}
