package co.ranikstore.catalog.service;

import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.persistence.ProductBaseRepository;
import co.ranikstore.catalog.persistence.CatalogPersistenceErrorClassifier;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.persistence.ProductVariantRepository;
import co.ranikstore.catalog.service.exception.CatalogOperationNotAllowedException;
import co.ranikstore.catalog.service.exception.CatalogResourceNotFoundException;
import co.ranikstore.catalog.service.exception.DuplicateSkuException;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;
import co.ranikstore.inventory.service.InventoryService;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductVariantService {

    private static final int SKU_MAX_LENGTH = 40;

    private final ProductVariantRepository variants;
    private final ProductBaseRepository products;
    private final InventoryService inventoryService;

    public ProductVariantService(
            ProductVariantRepository variants,
            ProductBaseRepository products,
            InventoryService inventoryService) {
        this.variants = variants;
        this.products = products;
        this.inventoryService = inventoryService;
    }

    @Transactional
    public ProductVariant create(String baseProductId, ProductVariantData data) {
        ProductBase product = requireActiveProduct(baseProductId);
        ValidatedVariantData normalized = validate(data);
        ensureSkuAvailable(normalized.sku(), null);
        ProductVariant variant = save(new ProductVariant(
                product,
                normalized.sku(),
                normalized.presentationGrams(),
                normalized.grindMode(),
                normalized.priceCop(),
                normalized.minimumStock()));
        inventoryService.initializeForVariant(variant);
        return variant;
    }

    @Transactional(readOnly = true)
    public ProductVariant getById(String id) {
        return variants.findById(CategoryService.requireId(id, "variante"))
                .orElseThrow(() -> new CatalogResourceNotFoundException("Variante", id));
    }

    @Transactional(readOnly = true)
    public ProductVariant getBySku(String sku) {
        String normalized = normalizeSku(sku);
        return variants.findBySkuIgnoreCase(normalized)
                .orElseThrow(() -> new CatalogResourceNotFoundException("Variante con SKU", normalized));
    }

    @Transactional(readOnly = true)
    public List<ProductVariant> listByProduct(String baseProductId) {
        String requiredId = CategoryService.requireId(baseProductId, "producto");
        if (!products.existsById(requiredId)) {
            throw new CatalogResourceNotFoundException("Producto", requiredId);
        }
        return variants.findAllByBaseProduct_IdOrderBySkuAsc(requiredId);
    }

    @Transactional(readOnly = true)
    public Page<ProductVariant> listByProduct(
            String baseProductId, String sku, Boolean active, Pageable pageable) {
        String requiredId = CategoryService.requireId(baseProductId, "producto");
        if (!products.existsById(requiredId)) {
            throw new CatalogResourceNotFoundException("Producto", requiredId);
        }
        String skuFilter = sku == null || sku.isBlank() ? null : normalizeSku(sku);
        Specification<ProductVariant> specification = (root, query, criteriaBuilder) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(criteriaBuilder.equal(root.get("baseProduct").get("id"), requiredId));
            if (skuFilter != null) {
                String escapedSku = skuFilter.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(criteriaBuilder.like(
                        criteriaBuilder.lower(root.get("sku")),
                        "%" + escapedSku + "%",
                        '\\'));
            }
            if (active != null) {
                predicates.add(criteriaBuilder.equal(root.get("active"), active));
            }
            return criteriaBuilder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return variants.findAll(specification, pageable);
    }

    @Transactional
    public ProductVariant update(String id, ProductVariantData data) {
        ProductVariant variant = getById(id);
        ValidatedVariantData normalized = validate(data);
        ensureSkuAvailable(normalized.sku(), variant.getId());

        variant.setSku(normalized.sku());
        variant.setPresentationGrams(normalized.presentationGrams());
        variant.setGrindMode(normalized.grindMode());
        variant.setPriceCop(normalized.priceCop());
        variant.setMinimumStock(normalized.minimumStock());
        return save(variant);
    }

    @Transactional
    public ProductVariant activate(String id) {
        ProductVariant variant = getById(id);
        if (!variant.getBaseProduct().isActive()) {
            throw new CatalogOperationNotAllowedException(
                    "No se puede activar una variante cuyo producto base está inactivo.");
        }
        variant.setActive(true);
        return variants.saveAndFlush(variant);
    }

    @Transactional
    public ProductVariant deactivate(String id) {
        ProductVariant variant = getById(id);
        variant.setActive(false);
        return variants.saveAndFlush(variant);
    }

    private ProductBase requireActiveProduct(String baseProductId) {
        String requiredId = CategoryService.requireId(baseProductId, "producto");
        ProductBase product = products.findById(requiredId)
                .orElseThrow(() -> new CatalogResourceNotFoundException("Producto", requiredId));
        if (!product.isActive()) {
            throw new CatalogOperationNotAllowedException("No se pueden crear variantes para un producto inactivo.");
        }
        return product;
    }

    private ValidatedVariantData validate(ProductVariantData data) {
        if (data == null) {
            throw new InvalidCatalogDataException("Los datos de la variante son obligatorios.");
        }
        String sku = normalizeSku(data.sku());
        CategoryService.requireMaxLength(sku, SKU_MAX_LENGTH, "El SKU");
        if (data.presentationGrams() <= 0) {
            throw new InvalidCatalogDataException("El peso de presentación debe ser mayor que cero.");
        }
        ProductVariant.GrindMode grindMode = parseGrindMode(data.grindMode());
        if (data.priceCop() == null || data.priceCop() < 0) {
            throw new InvalidCatalogDataException("El precio COP debe ser un entero no negativo.");
        }
        if (data.minimumStock() < 0) {
            throw new InvalidCatalogDataException("El stock mínimo no puede ser negativo.");
        }
        return new ValidatedVariantData(
                sku,
                data.presentationGrams(),
                grindMode,
                data.priceCop(),
                data.minimumStock());
    }

    private ProductVariant.GrindMode parseGrindMode(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidCatalogDataException("El tipo de molienda es obligatorio.");
        }
        try {
            return ProductVariant.GrindMode.valueOf(value.strip());
        } catch (IllegalArgumentException exception) {
            throw new InvalidCatalogDataException("El tipo de molienda no está permitido.");
        }
    }

    private String normalizeSku(String sku) {
        if (sku == null || sku.isBlank()) {
            throw new InvalidCatalogDataException("El SKU es obligatorio.");
        }
        return sku.strip().toUpperCase(Locale.ROOT);
    }

    private void ensureSkuAvailable(String sku, String excludedId) {
        variants.findBySkuIgnoreCase(sku).ifPresent(existing -> {
            if (!existing.getId().equals(excludedId)) {
                throw new DuplicateSkuException(sku);
            }
        });
    }

    private ProductVariant save(ProductVariant variant) {
        try {
            return variants.saveAndFlush(variant);
        } catch (RuntimeException failure) {
            if (CatalogPersistenceErrorClassifier.isUniqueConstraintViolation(failure)) {
                throw new DuplicateSkuException(variant.getSku());
            }
            throw failure;
        }
    }

    public record ProductVariantData(
            String sku,
            int presentationGrams,
            String grindMode,
            Long priceCop,
            int minimumStock) {
    }

    private record ValidatedVariantData(
            String sku,
            int presentationGrams,
            ProductVariant.GrindMode grindMode,
            Long priceCop,
            int minimumStock) {
    }
}
