package co.ranikstore.catalog.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import co.ranikstore.persistence.PersistenceSpikeApplication;
import co.ranikstore.inventory.persistence.Inventory;
import co.ranikstore.inventory.persistence.InventoryRepository;
import java.nio.file.Path;
import java.util.Arrays;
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

class CatalogPersistenceIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsCatalogSchemaEnforcesConstraintsAndPersistsAcrossRestart() {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("catalog-persistence-test.db");
        String categoryId;
        String baseProductId;
        String firstVariantId;

        try (ConfigurableApplicationContext firstRun = startApplication(jdbcUrl)) {
            ProductCategoryRepository categories = firstRun.getBean(ProductCategoryRepository.class);
            ProductBaseRepository products = firstRun.getBean(ProductBaseRepository.class);
            ProductVariantRepository variants = firstRun.getBean(ProductVariantRepository.class);
            ProductImageRepository images = firstRun.getBean(ProductImageRepository.class);
            InventoryRepository inventories = firstRun.getBean(InventoryRepository.class);
            JdbcTemplate jdbc = firstRun.getBean(JdbcTemplate.class);

            assertThat(jdbc.queryForObject("PRAGMA foreign_keys", Integer.class)).isEqualTo(1);
            assertThat(Arrays.stream(firstRun.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion())
                    .toList()).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'inventory'",
                    Integer.class)).isEqualTo(1);

            ProductCategory category = categories.saveAndFlush(
                    new ProductCategory("  Café   Especial  ", "Productos de café"));
            categoryId = category.getId();
            assertThat(categoryId).hasSize(36);
            assertThat(UUID.fromString(categoryId).toString()).isEqualTo(categoryId);
            assertThat(ProductCategory.normalizedNameKey("Café Especial"))
                    .isEqualTo(ProductCategory.normalizedNameKey("café especial"))
                    .isEqualTo(ProductCategory.normalizedNameKey("CAFÉ ESPECIAL"))
                    .isEqualTo(ProductCategory.normalizedNameKey("Café   Especial"))
                    .isEqualTo(ProductCategory.normalizedNameKey("\u00a0Café\u00a0Especial\u00a0"));
            assertThat(categories.findByNameKey(ProductCategory.normalizedNameKey("CAFÉ ESPECIAL")))
                    .get().extracting(ProductCategory::getId)
                    .isEqualTo(categoryId);

            assertCategoryNameDuplicate(categories, "café especial");
            assertCategoryNameDuplicate(categories, "CAFÉ ESPECIAL");
            assertCategoryNameDuplicate(categories, "Café   Especial");
            assertCategoryNameDuplicate(categories, "\u00a0Café\u00a0Especial\u00a0");

            ProductBase productDraft = new ProductBase(category, "Sierra Verde");
            productDraft.setDescription("Café de altura");
            productDraft.setOrigin("Colombia");
            productDraft.setRegion("Huila");
            productDraft.setVariety("Caturra");
            productDraft.setProcess("Lavado");
            productDraft.setFlavorNotes("Cítricos y panela");
            productDraft.setRoastProfile("Medio");
            ProductBase product = products.saveAndFlush(productDraft);
            baseProductId = product.getId();

            ProductVariant firstVariant = variants.saveAndFlush(new ProductVariant(
                    product, "RANIK-SV-250", 250, ProductVariant.GrindMode.WHOLE_BEAN, 28000L, 3));
            firstVariantId = firstVariant.getId();
            inventories.saveAndFlush(new Inventory(firstVariant));
            ProductVariant secondVariant = variants.saveAndFlush(new ProductVariant(
                    product, "RANIK-SV-500", 500, ProductVariant.GrindMode.GROUND, 52000L, 2));
            inventories.saveAndFlush(new Inventory(secondVariant));

            assertThat(variants.findAllByBaseProduct_Id(baseProductId))
                    .extracting(ProductVariant::getSku)
                    .containsExactlyInAnyOrder("RANIK-SV-250", "RANIK-SV-500");
            ProductBase persistedBase = products.findById(baseProductId).orElseThrow();
            assertThat(persistedBase.getFlavorNotes()).isEqualTo("Cítricos y panela");
            assertThat(persistedBase.getRoastProfile()).isEqualTo("Medio");
            assertThat(variants.count()).isEqualTo(2);
            assertThat(secondVariant.getPriceCop()).isEqualTo(52000L);

            assertThatThrownBy(() -> variants.saveAndFlush(new ProductVariant(
                    product, "ranik-sv-250", 250, ProductVariant.GrindMode.WHOLE_BEAN, 28000L, 0)))
                    .satisfies(exception -> assertThat(findSqliteException(exception).getResultCode())
                            .isEqualTo(SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE));

            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK, UUID.randomUUID().toString(), baseProductId, "NEGATIVE-PRICE", 250,
                    "WHOLE_BEAN", -1, 0);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK, UUID.randomUUID().toString(), baseProductId, "ZERO-WEIGHT", 0,
                    "WHOLE_BEAN", 1000, 0);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK, UUID.randomUUID().toString(), baseProductId, "NEGATIVE-MINIMUM", 250,
                    "GROUND", 1000, -1);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK, UUID.randomUUID().toString(), baseProductId, "INVALID-GRIND", 250,
                    "ESPRESSO", 1000, 0);

            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_base (id, category_id, name, active, created_at, updated_at)
                    VALUES (?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY,
                    UUID.randomUUID().toString(), UUID.randomUUID().toString(), "Huerfano");

            ProductImage mainImage = images.saveAndFlush(new ProductImage(
                    product, "products/sierra-verde/portada.jpg", "portada.jpg", "image/jpeg", true, 0));
            assertThat(mainImage.getId()).hasSize(36);
            assertThat(images.findAllByBaseProduct_IdOrderByDisplayOrderAsc(baseProductId))
                    .extracting(ProductImage::getRelativePath)
                    .containsExactly("products/sierra-verde/portada.jpg");
            assertThatThrownBy(() -> images.saveAndFlush(new ProductImage(
                    product, "products/sierra-verde/segunda.jpg", "segunda.jpg", "image/jpeg", true, 1)))
                    .satisfies(exception -> assertThat(findSqliteException(exception).getResultCode())
                            .isEqualTo(SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE));

            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, original_name, mime_type,
                         is_primary, display_order, created_at)
                    VALUES (?, ?, ?, ?, ?, 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK,
                    UUID.randomUUID().toString(), baseProductId, "../fuera.jpg", "fuera.jpg", "image/jpeg");
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, original_name, mime_type,
                         is_primary, display_order, created_at)
                    VALUES (?, ?, ?, ?, ?, 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK,
                    UUID.randomUUID().toString(), baseProductId, "products/sierra-verde/x.jpg",
                    "x.jpg", "application/octet-stream");

            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, 250, 'GROUND', 1000, 0, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY,
                    UUID.randomUUID().toString(), UUID.randomUUID().toString(), "FK-VARIANT");
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, mime_type, is_primary, display_order, created_at)
                    VALUES (?, ?, 'images/orphan.jpg', 'image/jpeg', 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY,
                    UUID.randomUUID().toString(), UUID.randomUUID().toString());

            assertSqlConstraintFailure(jdbc, "DELETE FROM product_category WHERE id = ?",
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER, categoryId);
            assertSqlConstraintFailure(jdbc, "DELETE FROM product_base WHERE id = ?",
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER, baseProductId);
            assertSqlConstraintFailure(jdbc, "DELETE FROM product_variant WHERE id = ?",
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER, firstVariantId);
            assertSqliteFailure(() -> variants.deleteById(firstVariantId),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM product_variant WHERE id = ?", Integer.class, firstVariantId)).isEqualTo(1);

            assertImagePathCheck(jdbc, baseProductId, "/absolute/image.jpg");
            assertImagePathCheck(jdbc, baseProductId, "C:\\images\\image.jpg");
            assertImagePathCheck(jdbc, baseProductId, "\\\\server\\share\\image.jpg");
            assertImagePathCheck(jdbc, baseProductId, "images/../outside.jpg");
            assertImagePathCheck(jdbc, baseProductId, "images\\..\\outside.jpg");
            assertThatThrownBy(() -> images.saveAndFlush(new ProductImage(
                    product, "images/../outside.jpg", "outside.jpg", "image/jpeg", false, 2)))
                    .hasRootCauseInstanceOf(IllegalArgumentException.class);

            ProductCategory maxLengthCategory = categories.saveAndFlush(new ProductCategory("C".repeat(100)));
            assertThat(maxLengthCategory.getName()).hasSize(100);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_category (id, name, name_key, active, created_at, updated_at)
                    VALUES (?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), "C".repeat(101), "c".repeat(101));

            ProductBase maxLengthProduct = products.saveAndFlush(
                    new ProductBase(category, "P".repeat(160)));
            assertThat(maxLengthProduct.getName()).hasSize(160);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_base (id, category_id, name, active, created_at, updated_at)
                    VALUES (?, ?, ?, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), categoryId, "P".repeat(161));

            ProductVariant maxLengthSku = variants.saveAndFlush(new ProductVariant(
                    product, "S".repeat(40), 100, ProductVariant.GrindMode.GROUND, 0L, 0));
            inventories.saveAndFlush(new Inventory(maxLengthSku));
            assertThat(maxLengthSku.getSku()).hasSize(40);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, ?, 100, 'GROUND', 0, 0, 1, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), baseProductId, "S".repeat(41));

            ProductImage maxLengthImage = images.saveAndFlush(new ProductImage(
                    product,
                    "p".repeat(1000),
                    "n".repeat(255),
                    "image/" + "x".repeat(121),
                    false,
                    10));
            assertThat(maxLengthImage.getRelativePath()).hasSize(1000);
            assertThat(maxLengthImage.getOriginalName()).hasSize(255);
            assertThat(maxLengthImage.getMimeType()).hasSize(127);
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, original_name, mime_type,
                         is_primary, display_order, created_at)
                    VALUES (?, ?, ?, 'name.jpg', 'image/jpeg', 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), baseProductId, "p".repeat(1001));
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, original_name, mime_type,
                         is_primary, display_order, created_at)
                    VALUES (?, ?, 'images/name.jpg', ?, 'image/jpeg', 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), baseProductId, "n".repeat(256));
            assertSqlConstraintFailure(jdbc, """
                    INSERT INTO product_image
                        (id, base_product_id, relative_path, mime_type, is_primary, display_order, created_at)
                    VALUES (?, ?, 'images/name.jpg', ?, 0, 0, 0)
                    """, SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER,
                    UUID.randomUUID().toString(), baseProductId, "image/" + "x".repeat(122));

            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM product_category WHERE id = ?", Integer.class, categoryId)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM product_base WHERE id = ?", Integer.class, baseProductId)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM product_variant WHERE id = ?", Integer.class, firstVariantId)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory", Integer.class)).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT MIN(quantity_on_hand) FROM inventory", Integer.class)).isZero();
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM product_image WHERE base_product_id = ? AND is_primary = 1",
                    Integer.class, baseProductId)).isEqualTo(1);
        }

        try (ConfigurableApplicationContext secondRun = startApplication(jdbcUrl)) {
            JdbcTemplate jdbc = secondRun.getBean(JdbcTemplate.class);
            ProductCategoryRepository categories = secondRun.getBean(ProductCategoryRepository.class);
            ProductBaseRepository products = secondRun.getBean(ProductBaseRepository.class);
            ProductVariantRepository variants = secondRun.getBean(ProductVariantRepository.class);
            ProductImageRepository images = secondRun.getBean(ProductImageRepository.class);
            InventoryRepository inventories = secondRun.getBean(InventoryRepository.class);

            assertThat(categories.findById(categoryId)).isPresent();
            assertThat(products.findById(baseProductId).orElseThrow().getName()).isEqualTo("Sierra Verde");
            assertThat(variants.findAllByBaseProduct_Id(baseProductId)).hasSize(3);
            assertThat(inventories.count()).isEqualTo(3);
            assertThat(inventories.findAll()).extracting(Inventory::getQuantityOnHand).containsOnly(0);
            assertThat(images.findAllByBaseProduct_IdOrderByDisplayOrderAsc(baseProductId)).hasSize(2);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                    Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '2' AND success = 1",
                    Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '3' AND success = 1",
                    Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '4' AND success = 1",
                    Integer.class)).isEqualTo(1);
            assertThat(Arrays.stream(secondRun.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion())
                    .toList()).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        }
    }

    private void assertCategoryNameDuplicate(ProductCategoryRepository categories, String name) {
        assertSqliteFailure(() -> categories.saveAndFlush(new ProductCategory(name)),
                SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE);
    }

    private void assertImagePathCheck(JdbcTemplate jdbc, String baseProductId, String path) {
        assertSqlConstraintFailure(jdbc, """
                INSERT INTO product_image
                    (id, base_product_id, relative_path, mime_type, is_primary, display_order, created_at)
                VALUES (?, ?, ?, 'image/jpeg', 0, 0, 0)
                """, SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK,
                UUID.randomUUID().toString(), baseProductId, path);
    }

    private void assertSqlConstraintFailure(
            JdbcTemplate jdbc, String sql, SQLiteErrorCode expectedCode, Object... parameters) {
        assertSqliteFailure(() -> jdbc.update(sql, parameters), expectedCode);
    }

    private void assertSqliteFailure(Runnable operation, SQLiteErrorCode expectedCode) {
        Throwable thrown = catchThrowable(operation::run);
        assertThat(thrown).as("La operación debe fallar por una restricción SQLite").isNotNull();
        assertThat(findSqliteException(thrown).getResultCode()).isEqualTo(expectedCode);
    }

    private SQLiteException findSqliteException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && !(current instanceof SQLiteException)) {
            current = current.getCause();
        }
        assertThat(current).as("La causa debe ser una excepción SQLite").isNotNull();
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
