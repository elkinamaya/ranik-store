package co.ranikstore.catalog.service;

import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.persistence.ProductCategoryRepository;
import co.ranikstore.catalog.persistence.CatalogPersistenceErrorClassifier;
import co.ranikstore.catalog.service.exception.CatalogResourceNotFoundException;
import co.ranikstore.catalog.service.exception.DuplicateCategoryNameException;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private static final int NAME_MAX_LENGTH = 100;
    private static final int DESCRIPTION_MAX_LENGTH = 500;

    private final ProductCategoryRepository categories;

    public CategoryService(ProductCategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional
    public ProductCategory create(CategoryData data) {
        CategoryData normalized = normalize(data);
        ensureNameAvailable(normalized.name(), null);
        return save(new ProductCategory(normalized.name(), normalized.description()));
    }

    @Transactional(readOnly = true)
    public ProductCategory getById(String id) {
        return categories.findById(requireId(id, "categoría"))
                .orElseThrow(() -> new CatalogResourceNotFoundException("Categoría", id));
    }

    @Transactional(readOnly = true)
    public List<ProductCategory> list() {
        return categories.findAllByOrderByNameAsc();
    }

    @Transactional
    public ProductCategory update(String id, CategoryData data) {
        ProductCategory category = getById(id);
        CategoryData normalized = normalize(data);
        ensureNameAvailable(normalized.name(), category.getId());
        category.setName(normalized.name());
        category.setDescription(normalized.description());
        return save(category);
    }

    @Transactional
    public ProductCategory activate(String id) {
        ProductCategory category = getById(id);
        category.setActive(true);
        return categories.saveAndFlush(category);
    }

    @Transactional
    public ProductCategory deactivate(String id) {
        ProductCategory category = getById(id);
        category.setActive(false);
        return categories.saveAndFlush(category);
    }

    private CategoryData normalize(CategoryData data) {
        if (data == null || data.name() == null) {
            throw new InvalidCatalogDataException("El nombre de la categoría es obligatorio.");
        }
        String name = data.name().strip();
        if (ProductCategory.normalizedNameKey(name).isBlank()) {
            throw new InvalidCatalogDataException("El nombre de la categoría es obligatorio.");
        }
        requireMaxLength(name, NAME_MAX_LENGTH, "El nombre de la categoría");
        requireMaxLength(data.description(), DESCRIPTION_MAX_LENGTH, "La descripción de la categoría");
        return new CategoryData(name, data.description());
    }

    private void ensureNameAvailable(String name, String excludedId) {
        String key = ProductCategory.normalizedNameKey(name);
        categories.findByNameKey(key).ifPresent(existing -> {
            if (!existing.getId().equals(excludedId)) {
                throw new DuplicateCategoryNameException(name);
            }
        });
    }

    private ProductCategory save(ProductCategory category) {
        try {
            return categories.saveAndFlush(category);
        } catch (RuntimeException failure) {
            if (CatalogPersistenceErrorClassifier.isUniqueConstraintViolation(failure)) {
                throw new DuplicateCategoryNameException(category.getName());
            }
            throw failure;
        }
    }

    static String requireId(String id, String resource) {
        if (id == null || id.isBlank()) {
            throw new InvalidCatalogDataException("El identificador de " + resource + " es obligatorio.");
        }
        return id;
    }

    static void requireMaxLength(String value, int maxLength, String label) {
        if (value != null && value.codePointCount(0, value.length()) > maxLength) {
            throw new InvalidCatalogDataException(label + " supera el máximo de " + maxLength + " caracteres.");
        }
    }

    public record CategoryData(String name, String description) {
    }
}
