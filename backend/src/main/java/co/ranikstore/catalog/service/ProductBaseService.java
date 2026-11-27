package co.ranikstore.catalog.service;

import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.persistence.ProductBaseRepository;
import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.persistence.ProductCategoryRepository;
import co.ranikstore.catalog.service.exception.CatalogOperationNotAllowedException;
import co.ranikstore.catalog.service.exception.CatalogResourceNotFoundException;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductBaseService {

    private static final int NAME_MAX_LENGTH = 160;
    private static final int DESCRIPTION_MAX_LENGTH = 2000;
    private static final int FIELD_MAX_LENGTH = 160;
    private static final int FLAVOR_NOTES_MAX_LENGTH = 1000;
    private static final int ROAST_PROFILE_MAX_LENGTH = 500;

    private final ProductBaseRepository products;
    private final ProductCategoryRepository categories;

    public ProductBaseService(ProductBaseRepository products, ProductCategoryRepository categories) {
        this.products = products;
        this.categories = categories;
    }

    @Transactional
    public ProductBase create(String categoryId, ProductBaseData data) {
        ProductCategory category = requireActiveCategory(categoryId);
        ProductBaseData normalized = validate(data);
        ProductBase product = new ProductBase(category, normalized.name());
        apply(product, normalized);
        return products.saveAndFlush(product);
    }

    @Transactional(readOnly = true)
    public ProductBase getById(String id) {
        return products.findById(CategoryService.requireId(id, "producto"))
                .orElseThrow(() -> new CatalogResourceNotFoundException("Producto", id));
    }

    @Transactional(readOnly = true)
    public List<ProductBase> list(String name, String categoryId, Boolean active) {
        String categoryFilter = normalizeFilter(categoryId);
        String nameFilter = normalizeFilter(name);
        List<ProductBase> candidates;
        if (categoryFilter != null && active != null) {
            candidates = products.findAllByCategory_IdAndActiveOrderByNameAsc(categoryFilter, active);
        } else if (categoryFilter != null) {
            candidates = products.findAllByCategory_IdOrderByNameAsc(categoryFilter);
        } else if (active != null) {
            candidates = products.findAllByActiveOrderByNameAsc(active);
        } else {
            candidates = products.findAllByOrderByNameAsc();
        }

        if (nameFilter == null) return candidates;
        String normalizedName = nameFilter.toLowerCase(Locale.ROOT);
        return candidates.stream()
                .filter(product -> product.getName().toLowerCase(Locale.ROOT).contains(normalizedName))
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ProductBase> search(String name, String categoryId, Boolean active, Pageable pageable) {
        String nameFilter = normalizeFilter(name);
        String categoryFilter = normalizeFilter(categoryId);
        Specification<ProductBase> specification = (root, query, criteriaBuilder) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (nameFilter != null) {
                String escapedName = nameFilter.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(criteriaBuilder.like(
                        criteriaBuilder.lower(root.get("name")),
                        "%" + escapedName + "%",
                        '\\'));
            }
            if (categoryFilter != null) {
                predicates.add(criteriaBuilder.equal(root.get("category").get("id"), categoryFilter));
            }
            if (active != null) {
                predicates.add(criteriaBuilder.equal(root.get("active"), active));
            }
            return criteriaBuilder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return products.findAll(specification, pageable);
    }

    @Transactional
    public ProductBase update(String id, ProductBaseData data) {
        ProductBase product = getById(id);
        ProductBaseData normalized = validate(data);
        apply(product, normalized);
        return products.saveAndFlush(product);
    }

    @Transactional
    public ProductBase update(String id, String categoryId, ProductBaseData data) {
        ProductBase product = getById(id);
        ProductCategory category = requireActiveCategory(categoryId);
        ProductBaseData normalized = validate(data);
        product.setCategory(category);
        apply(product, normalized);
        return products.saveAndFlush(product);
    }

    @Transactional
    public ProductBase changeCategory(String id, String categoryId) {
        ProductBase product = getById(id);
        product.setCategory(requireActiveCategory(categoryId));
        return products.saveAndFlush(product);
    }

    @Transactional
    public ProductBase activate(String id) {
        ProductBase product = getById(id);
        product.setActive(true);
        return products.saveAndFlush(product);
    }

    @Transactional
    public ProductBase deactivate(String id) {
        ProductBase product = getById(id);
        product.setActive(false);
        return products.saveAndFlush(product);
    }

    private ProductCategory requireActiveCategory(String categoryId) {
        String requiredId = CategoryService.requireId(categoryId, "categoría");
        ProductCategory category = categories.findById(requiredId)
                .orElseThrow(() -> new CatalogResourceNotFoundException("Categoría", requiredId));
        if (!category.isActive()) {
            throw new CatalogOperationNotAllowedException("No se puede asignar una categoría inactiva.");
        }
        return category;
    }

    private ProductBaseData validate(ProductBaseData data) {
        if (data == null || data.name() == null || data.name().isBlank()) {
            throw new InvalidCatalogDataException("El nombre del producto es obligatorio.");
        }
        String name = data.name().strip();
        CategoryService.requireMaxLength(name, NAME_MAX_LENGTH, "El nombre del producto");
        CategoryService.requireMaxLength(data.description(), DESCRIPTION_MAX_LENGTH, "La descripción del producto");
        CategoryService.requireMaxLength(data.origin(), FIELD_MAX_LENGTH, "El origen");
        CategoryService.requireMaxLength(data.region(), FIELD_MAX_LENGTH, "La región");
        CategoryService.requireMaxLength(data.variety(), FIELD_MAX_LENGTH, "La variedad");
        CategoryService.requireMaxLength(data.process(), FIELD_MAX_LENGTH, "El proceso");
        CategoryService.requireMaxLength(data.flavorNotes(), FLAVOR_NOTES_MAX_LENGTH, "Las notas de sabor");
        CategoryService.requireMaxLength(data.roastProfile(), ROAST_PROFILE_MAX_LENGTH, "El perfil de tueste");
        return new ProductBaseData(
                name,
                data.description(),
                data.origin(),
                data.region(),
                data.variety(),
                data.process(),
                data.flavorNotes(),
                data.roastProfile());
    }

    private void apply(ProductBase product, ProductBaseData data) {
        product.setName(data.name());
        product.setDescription(data.description());
        product.setOrigin(data.origin());
        product.setRegion(data.region());
        product.setVariety(data.variety());
        product.setProcess(data.process());
        product.setFlavorNotes(data.flavorNotes());
        product.setRoastProfile(data.roastProfile());
    }

    private String normalizeFilter(String filter) {
        if (filter == null || filter.isBlank()) return null;
        return filter.strip();
    }

    public record ProductBaseData(
            String name,
            String description,
            String origin,
            String region,
            String variety,
            String process,
            String flavorNotes,
            String roastProfile) {
    }
}
