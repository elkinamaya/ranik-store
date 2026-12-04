package co.ranikstore.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import co.ranikstore.catalog.persistence.ProductBaseRepository;
import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.persistence.ProductCategoryRepository;
import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.persistence.ProductVariantRepository;
import co.ranikstore.catalog.service.CategoryService.CategoryData;
import co.ranikstore.catalog.service.ProductBaseService.ProductBaseData;
import co.ranikstore.catalog.service.ProductVariantService.ProductVariantData;
import co.ranikstore.catalog.service.exception.CatalogOperationNotAllowedException;
import co.ranikstore.catalog.service.exception.CatalogResourceNotFoundException;
import co.ranikstore.catalog.service.exception.DuplicateCategoryNameException;
import co.ranikstore.catalog.service.exception.DuplicateSkuException;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;
import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

class CatalogServicesIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesCatalogBusinessRulesTransactionallyUsingRealSqlite() {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("catalog-services-test.db");
        try (ConfigurableApplicationContext context = startApplication(jdbcUrl)) {
            CategoryService categoryService = context.getBean(CategoryService.class);
            ProductBaseService productService = context.getBean(ProductBaseService.class);
            ProductVariantService variantService = context.getBean(ProductVariantService.class);
            ProductCategoryRepository categories = context.getBean(ProductCategoryRepository.class);
            ProductBaseRepository products = context.getBean(ProductBaseRepository.class);
            ProductVariantRepository variants = context.getBean(ProductVariantRepository.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            String suffix = UUID.randomUUID().toString().substring(0, 8);

            assertThat(context.getBean(Flyway.class).info().applied())
                    .extracting(info -> info.getVersion().getVersion())
                    .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");

            ProductCategory categoryA = categoryService.create(
                    new CategoryData("  Categoría A " + suffix + "  ", "Café de origen"));
            ProductCategory categoryB = categoryService.create(new CategoryData("Categoría B " + suffix, null));
            ProductCategory inactiveCategory = categoryService.create(
                    new CategoryData("Categoría inactiva " + suffix, null));
            ProductCategory normalizedCategory = categoryService.create(new CategoryData(" Café Especial ", null));

            assertThat(categoryA.getName()).isEqualTo("Categoría A " + suffix);
            assertThat(categoryService.getById(categoryA.getId()).getId()).isEqualTo(categoryA.getId());
            assertThat(categoryService.list()).extracting(ProductCategory::getId).contains(categoryA.getId());
            assertThatThrownBy(() -> categoryService.create(new CategoryData("  ", null)))
                    .isInstanceOf(InvalidCatalogDataException.class);
            assertThatThrownBy(() -> categoryService.create(new CategoryData("C".repeat(101), null)))
                    .isInstanceOf(InvalidCatalogDataException.class);
            assertThatThrownBy(() -> categoryService.create(new CategoryData("CAFÉ   ESPECIAL", null)))
                    .isInstanceOf(DuplicateCategoryNameException.class);

            ProductCategory updatedCategory = categoryService.update(
                    categoryA.getId(), new CategoryData("Categoría A actualizada " + suffix, "Descripción nueva"));
            assertThat(updatedCategory.getDescription()).isEqualTo("Descripción nueva");
            assertThatThrownBy(() -> categoryService.update(
                    categoryA.getId(), new CategoryData("café   especial", "no debe guardarse")))
                    .isInstanceOf(DuplicateCategoryNameException.class);
            assertThat(categoryService.getById(categoryA.getId()).getName())
                    .isEqualTo("Categoría A actualizada " + suffix);

            categoryService.deactivate(inactiveCategory.getId());
            assertThat(categoryService.getById(inactiveCategory.getId()).isActive()).isFalse();
            assertThatThrownBy(() -> productService.create(
                    inactiveCategory.getId(), productData("No asignable " + suffix)))
                    .isInstanceOf(CatalogOperationNotAllowedException.class);
            assertThatThrownBy(() -> productService.create(
                    UUID.randomUUID().toString(), productData("Categoría inexistente " + suffix)))
                    .isInstanceOf(CatalogResourceNotFoundException.class);
            categoryService.activate(inactiveCategory.getId());
            assertThat(categoryService.getById(inactiveCategory.getId()).isActive()).isTrue();

            ProductBase product = productService.create(categoryA.getId(), productData("Sierra Verde " + suffix));
            assertThat(product.getCategory().getId()).isEqualTo(categoryA.getId());
            assertThat(productService.getById(product.getId()).getOrigin()).isEqualTo("Colombia");
            assertThat(variantService.listByProduct(product.getId())).isEmpty();
            assertThatThrownBy(() -> productService.create(categoryA.getId(), productData("P".repeat(161))))
                    .isInstanceOf(InvalidCatalogDataException.class);
            ProductBase updatedProduct = productService.update(product.getId(), new ProductBaseData(
                    "Sierra Verde actualizada " + suffix,
                    "Descripción comercial",
                    "Colombia",
                    "Huila",
                    "Caturra",
                    "Lavado",
                    "Cítricos",
                    "Medio"));
            assertThat(updatedProduct.getFlavorNotes()).isEqualTo("Cítricos");
            assertThat(productService.list("actualizada " + suffix, categoryA.getId(), true))
                    .extracting(ProductBase::getId).containsExactly(product.getId());
            assertThat(productService.list(null, categoryB.getId(), true)).isEmpty();

            assertThatThrownBy(() -> productService.update(product.getId(), productData("   ")))
                    .isInstanceOf(InvalidCatalogDataException.class);
            assertThat(productService.getById(product.getId()).getName())
                    .isEqualTo("Sierra Verde actualizada " + suffix);
            productService.changeCategory(product.getId(), categoryB.getId());
            assertThat(productService.getById(product.getId()).getCategory().getId()).isEqualTo(categoryB.getId());
            categoryService.deactivate(categoryB.getId());
            assertThat(productService.getById(product.getId()).isActive()).isTrue();
            assertThatThrownBy(() -> productService.changeCategory(product.getId(), categoryB.getId()))
                    .isInstanceOf(CatalogOperationNotAllowedException.class);
            productService.changeCategory(product.getId(), categoryA.getId());
            categoryService.activate(categoryB.getId());

            ProductVariant variantA = variantService.create(product.getId(), new ProductVariantData(
                    "  grano-a-" + suffix + "  ", 250, "WHOLE_BEAN", 28000L, 3));
            ProductVariant variantB = variantService.create(product.getId(), new ProductVariantData(
                    "molido-b-" + suffix, 500, "GROUND", 52000L, 2));
            assertThat(variantA.getSku()).isEqualTo("GRANO-A-" + suffix.toUpperCase(Locale.ROOT));
            assertThat(variantService.getById(variantA.getId()).getPriceCop()).isEqualTo(28000L);
            assertThat(variantService.getBySku(variantA.getSku().toLowerCase()).getId()).isEqualTo(variantA.getId());
            assertThat(variantService.listByProduct(product.getId()))
                    .extracting(ProductVariant::getId).containsExactlyInAnyOrder(variantA.getId(), variantB.getId());
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM inventory WHERE variant_id IN (?, ?)",
                    Integer.class, variantA.getId(), variantB.getId())).isEqualTo(2);
            assertThat(jdbc.queryForObject(
                    "SELECT MIN(quantity_on_hand) FROM inventory WHERE variant_id IN (?, ?)",
                    Integer.class, variantA.getId(), variantB.getId())).isZero();

            assertThatThrownBy(() -> variantService.create(product.getId(), new ProductVariantData(
                    variantA.getSku().toLowerCase(), 250, "WHOLE_BEAN", 28000L, 0)))
                    .isInstanceOf(DuplicateSkuException.class);
            variantService.deactivate(variantA.getId());
            assertThatThrownBy(() -> variantService.create(product.getId(), new ProductVariantData(
                    variantA.getSku(), 250, "WHOLE_BEAN", 28000L, 0)))
                    .isInstanceOf(DuplicateSkuException.class);
            assertInvalidVariant(variantService, product.getId(), "S".repeat(41),
                    100, "GROUND", 0L, 0);

            ProductVariant updatedVariant = variantService.update(variantB.getId(), new ProductVariantData(
                    " actualizado-" + suffix,
                    750,
                    "GROUND",
                    60000L,
                    4));
            assertThat(updatedVariant.getId()).isEqualTo(variantB.getId());
            assertThat(updatedVariant.getSku()).isEqualTo("ACTUALIZADO-" + suffix.toUpperCase(Locale.ROOT));
            assertThat(updatedVariant.getPresentationGrams()).isEqualTo(750);
            assertThat(updatedVariant.getPriceCop()).isEqualTo(60000L);

            assertThatThrownBy(() -> variantService.update(variantB.getId(), new ProductVariantData(
                    variantA.getSku(), 750, "GROUND", 60000L, 4)))
                    .isInstanceOf(DuplicateSkuException.class);
            assertThat(variantService.getById(variantB.getId()).getSku()).isEqualTo(updatedVariant.getSku());

            assertInvalidVariant(variantService, product.getId(), "ZERO-WEIGHT-" + suffix,
                    0, "GROUND", 0L, 0);
            assertInvalidVariant(variantService, product.getId(), "NEGATIVE-WEIGHT-" + suffix,
                    -1, "GROUND", 0L, 0);
            assertInvalidVariant(variantService, product.getId(), "NEGATIVE-PRICE-" + suffix,
                    100, "GROUND", -1L, 0);
            assertInvalidVariant(variantService, product.getId(), "NEGATIVE-STOCK-" + suffix,
                    100, "GROUND", 0L, -1);
            assertInvalidVariant(variantService, product.getId(), "MISSING-GRIND-" + suffix,
                    100, null, 0L, 0);
            assertInvalidVariant(variantService, product.getId(), "INVALID-GRIND-" + suffix,
                    100, "ESPRESSO", 0L, 0);
            assertInvalidVariant(variantService, product.getId(), "MISSING-PRICE-" + suffix,
                    100, "GROUND", null, 0);
            assertInvalidVariant(variantService, product.getId(), " ",
                    100, "GROUND", 0L, 0);

            variantService.activate(variantA.getId());
            assertThat(variantService.getById(variantA.getId()).isActive()).isTrue();
            productService.deactivate(product.getId());
            assertThat(productService.list(null, categoryA.getId(), false))
                    .extracting(ProductBase::getId).containsExactly(product.getId());
            assertThat(variantService.listByProduct(product.getId())).hasSize(2);
            assertThatThrownBy(() -> variantService.create(product.getId(), new ProductVariantData(
                    "NO-PRODUCTO-ACTIVO-" + suffix, 100, "GROUND", 0L, 0)))
                    .isInstanceOf(CatalogOperationNotAllowedException.class);
            productService.activate(product.getId());
            assertThat(productService.getById(product.getId()).isActive()).isTrue();
            productService.deactivate(product.getId());
            variantService.deactivate(variantA.getId());
            assertThatThrownBy(() -> variantService.activate(variantA.getId()))
                    .isInstanceOf(CatalogOperationNotAllowedException.class);

            assertThatThrownBy(() -> variants.deleteById(variantA.getId()))
                    .hasRootCauseInstanceOf(SQLiteException.class)
                    .satisfies(exception -> assertThat(findSqliteException(exception).getResultCode())
                            .isEqualTo(SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER));
            assertThat(variantService.getById(variantA.getId()).getId()).isEqualTo(variantA.getId());
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'inventory'",
                    Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory", Integer.class)).isEqualTo(2);
            assertThat(categories.findById(normalizedCategory.getId())).isPresent();
            assertThat(products.findById(product.getId())).isPresent();
        }
    }

    private void assertInvalidVariant(
            ProductVariantService service,
            String productId,
            String sku,
            int grams,
            String grindMode,
            Long price,
            int minimumStock) {
        assertThatThrownBy(() -> service.create(productId,
                new ProductVariantData(sku, grams, grindMode, price, minimumStock)))
                .isInstanceOf(InvalidCatalogDataException.class);
    }

    private ProductBaseData productData(String name) {
        return new ProductBaseData(name, "Descripción", "Colombia", "Huila", "Caturra", "Lavado", null, "Medio");
    }

    private SQLiteException findSqliteException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && !(current instanceof SQLiteException)) {
            current = current.getCause();
        }
        assertThat(current).isNotNull();
        return (SQLiteException) current;
    }

    private ConfigurableApplicationContext startApplication(String jdbcUrl) {
        return new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.datasource.url=" + jdbcUrl,
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=1",
                        "spring.main.banner-mode=off")
                .run();
    }
}
