package co.ranikstore.payments.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PaymentBalanceSnapshotMigrationIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void migrationAddsNullableSnapshotWithoutBackfillingExistingPayments() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("payments-before-v10.db");
        Flyway.configure()
                .dataSource(jdbcUrl, "", "")
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("9"))
                .load()
                .migrate();

        String orderId = UUID.randomUUID().toString();
        String paymentId = UUID.randomUUID().toString();
        long now = Instant.now().toEpochMilli();
        try (Connection connection = DriverManager.getConnection(jdbcUrl);
                PreparedStatement order = connection.prepareStatement("""
                        INSERT INTO customer_order(
                            id, order_number, buyer_name_snapshot, status, channel, delivery_mode,
                            placed_at, subtotal_cop, shipping_cop, total_cop, created_at, updated_at, version)
                        VALUES (?, 'ORD-LEGACY', 'Comprador anterior', 'RECIBIDO', 'PRESENCIAL', 'PICKUP',
                            ?, 10000, 0, 10000, ?, ?, 0)
                        """);
                PreparedStatement payment = connection.prepareStatement("""
                        INSERT INTO payment(
                            id, order_id, method, amount_received_cop, received_at, status, created_at, version)
                        VALUES (?, ?, 'CASH', 2500, ?, 'RECEIVED', ?, 0)
                        """)) {
            order.setString(1, orderId);
            order.setLong(2, now);
            order.setLong(3, now);
            order.setLong(4, now);
            order.executeUpdate();
            payment.setString(1, paymentId);
            payment.setString(2, orderId);
            payment.setLong(3, now);
            payment.setLong(4, now);
            payment.executeUpdate();
        }

        Flyway.configure()
                .dataSource(jdbcUrl, "", "")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
                PreparedStatement query = connection.prepareStatement(
                        "SELECT balance_after_cop FROM payment WHERE id = ?")) {
            query.setString(1, paymentId);
            try (ResultSet result = query.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getObject("balance_after_cop")).isNull();
            }
        }
    }
}
