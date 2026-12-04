package co.ranikstore.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.persistence.ProductBaseRepository;
import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.persistence.ProductCategoryRepository;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.service.CategoryService;
import co.ranikstore.catalog.service.CategoryService.CategoryData;
import co.ranikstore.catalog.service.ProductBaseService;
import co.ranikstore.catalog.service.ProductBaseService.ProductBaseData;
import co.ranikstore.catalog.service.ProductVariantService;
import co.ranikstore.catalog.service.ProductVariantService.ProductVariantData;
import co.ranikstore.inventory.persistence.Inventory;
import co.ranikstore.inventory.persistence.InventoryMovement;
import co.ranikstore.inventory.persistence.InventoryMovementRepository;
import co.ranikstore.inventory.persistence.InventoryMovementType;
import co.ranikstore.inventory.persistence.InventoryRepository;
import co.ranikstore.inventory.service.InsufficientInventoryException;
import co.ranikstore.inventory.service.InvalidInventoryMovementException;
import co.ranikstore.inventory.service.InventoryNotFoundException;
import co.ranikstore.inventory.service.InventoryService;
import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Arrays;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

class InventoryIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsZeroInventoryRecordsAllMovementTypesAndRollsBackAtomicallyAcrossRestart() {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("inventory-domain-test.db");
        String variantId;
        String movementId;
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        try (ConfigurableApplicationContext context = startApplication(jdbcUrl)) {
            assertThat(Arrays.stream(context.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion()).toList())
                    .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
            assertThat(context.getBean(JdbcTemplate.class).queryForObject("PRAGMA foreign_keys", Integer.class))
                    .isEqualTo(1);

            CategoryService categories = context.getBean(CategoryService.class);
            ProductBaseService products = context.getBean(ProductBaseService.class);
            ProductVariantService variants = context.getBean(ProductVariantService.class);
            InventoryService inventoryService = context.getBean(InventoryService.class);
            InventoryRepository inventories = context.getBean(InventoryRepository.class);
            InventoryMovementRepository movements = context.getBean(InventoryMovementRepository.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);

            ProductCategory category = categories.create(new CategoryData("Inventario " + suffix, null));
            ProductBase product = products.create(category.getId(), new ProductBaseData(
                    "Café de prueba " + suffix, null, "Colombia", null, null, null, null, null));
            ProductVariant variant = variants.create(product.getId(), new ProductVariantData(
                    "INV-" + suffix, 250, "GROUND", 25000L, 2));
            variantId = variant.getId();

            Inventory inventory = inventoryService.getByVariantId(variantId);
            assertThat(UUID.fromString(inventory.getId()).toString()).isEqualTo(inventory.getId());
            assertThat(inventory.getQuantityOnHand()).isZero();
            assertThat(movements.findAllByVariant_IdOrderByOccurredAtDesc(variantId)).isEmpty();
            assertThat(inventories.count()).isEqualTo(1);
            assertSqliteFailure(() -> inventories.saveAndFlush(new Inventory(variant)), SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE);

            String referenceId = UUID.randomUUID().toString();
            InventoryMovement receipt = inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, 10, "Compra recibida", null, "PURCHASE", referenceId);
            InventoryMovement adjustmentIn = inventoryService.recordMovement(
                    variantId, InventoryMovementType.ADJUSTMENT_IN, 2, "Conteo con sobrante", null, null, null);
            InventoryMovement adjustmentOut = inventoryService.recordMovement(
                    variantId, InventoryMovementType.ADJUSTMENT_OUT, 3, "Conteo con faltante", "Revisión física", null, null);
            InventoryMovement damageOut = inventoryService.recordMovement(
                    variantId, InventoryMovementType.DAMAGE_OUT, 1, "Producto averiado", null, null, null);
            movementId = receipt.getId();

            assertThat(receipt.getBalanceAfter()).isEqualTo(10);
            assertThat(adjustmentIn.getBalanceAfter()).isEqualTo(12);
            assertThat(adjustmentOut.getBalanceAfter()).isEqualTo(9);
            assertThat(damageOut.getBalanceAfter()).isEqualTo(8);
            assertThat(receipt.getReferenceId()).isEqualTo(referenceId);
            assertThat(receipt.getOccurredAt()).isNotNull();
            assertThat(inventoryService.getByVariantId(variantId).getQuantityOnHand()).isEqualTo(8);
            assertThat(movements.count()).isEqualTo(4);

            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, 0, "Inválido", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, -1, "Inválido", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, null, 1, "Inválido", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, 1, " ", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, 1, "Motivo", null, null, "no-es-uuid"))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    "no-es-uuid", InventoryMovementType.RECEIPT, 1, "Motivo", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThatThrownBy(() -> inventoryService.getByVariantId(UUID.randomUUID().toString()))
                    .isInstanceOf(InventoryNotFoundException.class);

            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.ADJUSTMENT_OUT, 9, "Excede saldo", null, null, null))
                    .isInstanceOf(InsufficientInventoryException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.DAMAGE_OUT, Integer.MAX_VALUE, "Excede saldo", null, null, null))
                    .isInstanceOf(InsufficientInventoryException.class);
            assertThatThrownBy(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, Integer.MAX_VALUE, "Excede capacidad", null, null, null))
                    .isInstanceOf(InvalidInventoryMovementException.class);
            assertThat(inventoryService.getByVariantId(variantId).getQuantityOnHand()).isEqualTo(8);
            assertThat(movements.count()).isEqualTo(4);

            assertSqliteFailure(() -> jdbc.update(
                    "UPDATE inventory SET quantity_on_hand = -1 WHERE variant_id = ?", variantId),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK);
            assertSqliteFailure(() -> jdbc.update("DELETE FROM inventory WHERE variant_id = ?", variantId),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);
            assertSqliteFailure(() -> jdbc.update("UPDATE inventory_movement SET reason = 'editado' WHERE id = ?", movementId),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);
            assertSqliteFailure(() -> jdbc.update("DELETE FROM inventory_movement WHERE id = ?", movementId),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);
            assertSqliteFailure(() -> movements.deleteById(movementId), SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);

            assertSqliteFailure(() -> jdbc.update("""
                    INSERT INTO inventory_movement
                        (id, variant_id, type, quantity, occurred_at, reason, balance_after, created_at)
                    VALUES (?, ?, 'RECEIPT', 1, 0, 'FK inválida', 1, 0)
                    """, UUID.randomUUID().toString(), UUID.randomUUID().toString()),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_FOREIGNKEY);
            assertSqliteFailure(() -> jdbc.update("""
                    INSERT INTO inventory_movement
                        (id, variant_id, type, quantity, occurred_at, reason, balance_after, created_at)
                    VALUES (?, ?, 'INITIAL', 1, 0, 'Tipo no permitido', 1, 0)
                    """, UUID.randomUUID().toString(), variantId), SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK);
            assertSqliteFailure(() -> jdbc.update("""
                    INSERT INTO inventory_movement
                        (id, variant_id, type, quantity, occurred_at, reason, balance_after, created_at)
                    VALUES (?, ?, 'RECEIPT', 0, 0, 'Cantidad cero', 0, 0)
                    """, UUID.randomUUID().toString(), variantId), SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK);

            jdbc.execute("""
                    CREATE TRIGGER test_fail_inventory_movement_insert
                    BEFORE INSERT ON inventory_movement
                    BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END
                    """);
            assertSqliteFailure(() -> inventoryService.recordMovement(
                    variantId, InventoryMovementType.RECEIPT, 1, "Debe revertirse", null, null, null),
                    SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER);
            jdbc.execute("DROP TRIGGER test_fail_inventory_movement_insert");
            assertThat(inventoryService.getByVariantId(variantId).getQuantityOnHand()).isEqualTo(8);
            assertThat(movements.count()).isEqualTo(4);
        }

        try (ConfigurableApplicationContext restarted = startApplication(jdbcUrl)) {
            InventoryService inventoryService = restarted.getBean(InventoryService.class);
            InventoryMovementRepository movements = restarted.getBean(InventoryMovementRepository.class);
            JdbcTemplate jdbc = restarted.getBean(JdbcTemplate.class);
            assertThat(inventoryService.getByVariantId(variantId).getQuantityOnHand()).isEqualTo(8);
            assertThat(movements.count()).isEqualTo(4);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '4' AND success = 1", Integer.class))
                    .isEqualTo(1);
            assertThat(Arrays.stream(restarted.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion()).toList())
                    .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        }
    }

    @Test
    void migrationBackfillsExistingVariantsAtZeroWithoutCreatingMovements() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("inventory-backfill-test.db");
        String categoryId = UUID.randomUUID().toString();
        String productId = UUID.randomUUID().toString();
        String variantId = UUID.randomUUID().toString();

        Flyway.configure().dataSource(jdbcUrl, "", "").locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("3")).load().migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                statement.execute("""
                        INSERT INTO product_category (id, name, name_key, active, created_at, updated_at)
                        VALUES ('%s', 'Categoría previa', 'categoría previa', 1, 0, 0)
                        """.formatted(categoryId));
                statement.execute("""
                        INSERT INTO product_base (id, category_id, name, active, created_at, updated_at)
                        VALUES ('%s', '%s', 'Producto previo', 1, 0, 0)
                        """.formatted(productId, categoryId));
            }
            try (PreparedStatement insertVariant = connection.prepareStatement("""
                    INSERT INTO product_variant
                        (id, base_product_id, sku, presentation_grams, grind_mode, price_cop,
                         minimum_stock, active, created_at, updated_at)
                    VALUES (?, ?, 'PREEXISTENTE', 250, 'GROUND', 10000, 0, 1, 0, 0)
                    """)) {
                insertVariant.setString(1, variantId);
                insertVariant.setString(2, productId);
                insertVariant.executeUpdate();
            }
        }

        Flyway.configure().dataSource(jdbcUrl, "", "").locations("classpath:db/migration").load().migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            try (var result = statement.executeQuery("SELECT id, variant_id, quantity_on_hand FROM inventory")) {
                assertThat(result.next()).isTrue();
                String inventoryId = result.getString("id");
                assertThat(UUID.fromString(inventoryId).toString()).isEqualTo(inventoryId);
                assertThat(result.getString("variant_id")).isEqualTo(variantId);
                assertThat(result.getInt("quantity_on_hand")).isZero();
                assertThat(result.next()).isFalse();
            }
            try (var result = statement.executeQuery("SELECT COUNT(*) FROM inventory_movement")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isZero();
            }
        }

        try (ConfigurableApplicationContext context = startApplication(jdbcUrl)) {
            assertThat(context.getBean(InventoryRepository.class).findByVariant_Id(variantId)
                    .orElseThrow().getQuantityOnHand()).isZero();
        }
    }

    private void assertSqliteFailure(Runnable operation, SQLiteErrorCode expectedCode) {
        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(operation::run);
        assertThat(thrown).as("La operación debe fallar por la restricción SQLite esperada").isNotNull();
        SQLiteException sqlite = null;
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLiteException found) {
                sqlite = found;
                break;
            }
        }
        assertThat(sqlite != null).as("La causa de error debe provenir de SQLite").isTrue();
        assertThat(sqlite.getResultCode()).isEqualTo(expectedCode);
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
