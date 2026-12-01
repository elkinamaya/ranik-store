package co.ranikstore.reports.service;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.reports.api.dto.response.DashboardOrderActivity;
import co.ranikstore.reports.api.dto.response.DashboardResponse;
import co.ranikstore.reports.api.dto.response.InventoryReportResponse;
import co.ranikstore.reports.api.dto.response.InventoryStockRow;
import co.ranikstore.reports.api.dto.response.PaymentMethodBreakdown;
import co.ranikstore.reports.api.dto.response.ReceivableRow;
import co.ranikstore.reports.api.dto.response.ReceivablesReportResponse;
import co.ranikstore.reports.api.dto.response.ReceiptRow;
import co.ranikstore.reports.api.dto.response.ReceiptsReportResponse;
import co.ranikstore.reports.api.dto.response.ReportBreakdown;
import co.ranikstore.reports.api.dto.response.SalesOrderRow;
import co.ranikstore.reports.api.dto.response.SalesReportResponse;
import co.ranikstore.reports.api.dto.response.StockAlert;
import co.ranikstore.reports.domain.ReportDateRange;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ReportService {

    private static final String STOCK_SOURCE = """
            WITH reserved AS (
                SELECT variant_id, SUM(quantity) AS quantity_reserved
                FROM inventory_reservation
                WHERE status = 'RESERVED'
                GROUP BY variant_id
            ),
            stock AS (
                SELECT i.variant_id, pb.name AS product_name, pv.sku,
                       i.quantity_on_hand,
                       COALESCE(reserved.quantity_reserved, 0) AS quantity_reserved,
                       i.quantity_on_hand - COALESCE(reserved.quantity_reserved, 0) AS quantity_available,
                       pv.minimum_stock
                FROM inventory i
                JOIN product_variant pv ON pv.id = i.variant_id
                JOIN product_base pb ON pb.id = pv.base_product_id
                LEFT JOIN reserved ON reserved.variant_id = i.variant_id
            )
            """;

    private final JdbcTemplate jdbc;

    public ReportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public DashboardResponse dashboard(ReportDateRange range) {
        DashboardMetrics metrics = jdbc.queryForObject(
                """
                SELECT COUNT(*) AS order_count,
                       COALESCE(SUM(CASE WHEN status <> 'CANCELADO' THEN total_cop ELSE 0 END), 0)
                           AS sales_total_cop,
                       SUM(CASE WHEN status = 'RECIBIDO' THEN 1 ELSE 0 END) AS pending_order_count,
                       SUM(CASE WHEN status IN (
                           'CONFIRMADO', 'EN_PREPARACION', 'LISTO_PARA_ENVIO',
                           'ENVIADO', 'LISTO_PARA_RECOGIDA'
                       ) THEN 1 ELSE 0 END) AS in_progress_order_count
                FROM customer_order
                WHERE placed_at >= ? AND placed_at < ?
                """,
                (result, row) -> new DashboardMetrics(
                        result.getLong("order_count"),
                        result.getLong("sales_total_cop"),
                        result.getLong("pending_order_count"),
                        result.getLong("in_progress_order_count")),
                range.startInclusive().toEpochMilli(),
                range.endExclusive().toEpochMilli());
        long received = receivedTotal(range);
        long receivable = receivableTotal(range);
        StockCounts stockCounts = stockCounts();
        return new DashboardResponse(
                range.from(),
                range.to(),
                metrics.orderCount(),
                Long.toString(metrics.salesTotalCop()),
                Long.toString(received),
                Long.toString(receivable),
                metrics.pendingOrderCount(),
                metrics.inProgressOrderCount(),
                stockCounts.lowStockVariantCount(),
                stockCounts.outOfStockVariantCount(),
                openOrders(range),
                stockAlerts());
    }

    public SalesReportResponse sales(ReportDateRange range, int page, int size) {
        long from = range.startInclusive().toEpochMilli();
        long to = range.endExclusive().toEpochMilli();
        long orderCount = scalar(
                "SELECT COUNT(*) FROM customer_order WHERE placed_at >= ? AND placed_at < ?", from, to);
        long salesTotal = scalar(
                """
                SELECT COALESCE(SUM(total_cop), 0) FROM customer_order
                WHERE placed_at >= ? AND placed_at < ? AND status <> 'CANCELADO'
                """,
                from,
                to);
        List<ReportBreakdown> statusBreakdown = jdbc.query(
                """
                SELECT status AS group_key,
                       COUNT(*) AS record_count,
                       COALESCE(SUM(CASE WHEN status <> 'CANCELADO' THEN total_cop ELSE 0 END), 0) AS amount_cop
                FROM customer_order
                WHERE placed_at >= ? AND placed_at < ?
                GROUP BY status
                ORDER BY status
                """,
                (result, row) -> new ReportBreakdown(
                        result.getString("group_key"),
                        result.getLong("record_count"),
                        Long.toString(result.getLong("amount_cop"))),
                from,
                to);
        List<ReportBreakdown> channelBreakdown = jdbc.query(
                """
                SELECT channel AS group_key,
                       COUNT(*) AS record_count,
                       COALESCE(SUM(CASE WHEN status <> 'CANCELADO' THEN total_cop ELSE 0 END), 0) AS amount_cop
                FROM customer_order
                WHERE placed_at >= ? AND placed_at < ?
                GROUP BY channel
                ORDER BY channel
                """,
                (result, row) -> new ReportBreakdown(
                        result.getString("group_key"),
                        result.getLong("record_count"),
                        Long.toString(result.getLong("amount_cop"))),
                from,
                to);

        long offset = (long) page * size;
        List<SalesOrderRow> rows = jdbc.query(
                """
                SELECT id, order_number, placed_at, buyer_name_snapshot, status, channel, total_cop
                FROM customer_order
                WHERE placed_at >= ? AND placed_at < ?
                ORDER BY placed_at DESC, id DESC
                LIMIT ? OFFSET ?
                """,
                (result, row) -> new SalesOrderRow(
                        result.getString("id"),
                        result.getString("order_number"),
                        instant(result, "placed_at"),
                        result.getString("buyer_name_snapshot"),
                        result.getString("status"),
                        result.getString("channel"),
                        Long.toString(result.getLong("total_cop"))),
                from,
                to,
                size,
                offset);

        return new SalesReportResponse(
                range.from(),
                range.to(),
                Long.toString(salesTotal),
                orderCount,
                statusBreakdown,
                channelBreakdown,
                pageResponse(rows, page, size, orderCount));
    }

    public ReceiptsReportResponse receipts(ReportDateRange range, int page, int size) {
        long from = range.startInclusive().toEpochMilli();
        long to = range.endExclusive().toEpochMilli();
        long paymentCount = scalar(
                """
                SELECT COUNT(*) FROM payment
                WHERE status = 'RECEIVED' AND received_at >= ? AND received_at < ?
                """,
                from,
                to);
        long amount = scalar(
                """
                SELECT COALESCE(SUM(amount_received_cop), 0) FROM payment
                WHERE status = 'RECEIVED' AND received_at >= ? AND received_at < ?
                """,
                from,
                to);
        List<PaymentMethodBreakdown> methodBreakdown = jdbc.query(
                """
                SELECT method, method_label, COUNT(*) AS payment_count,
                       COALESCE(SUM(amount_received_cop), 0) AS amount_cop
                FROM payment
                WHERE status = 'RECEIVED' AND received_at >= ? AND received_at < ?
                GROUP BY method, method_label
                ORDER BY method, method_label
                """,
                (result, row) -> new PaymentMethodBreakdown(
                        result.getString("method"),
                        result.getString("method_label"),
                        result.getLong("payment_count"),
                        Long.toString(result.getLong("amount_cop"))),
                from,
                to);
        long offset = (long) page * size;
        List<ReceiptRow> rows = jdbc.query(
                """
                SELECT p.id, o.order_number, o.buyer_name_snapshot, p.received_at,
                       p.method, p.method_label, p.amount_received_cop, p.reference
                FROM payment p
                JOIN customer_order o ON o.id = p.order_id
                WHERE p.status = 'RECEIVED' AND p.received_at >= ? AND p.received_at < ?
                ORDER BY p.received_at DESC, p.id DESC
                LIMIT ? OFFSET ?
                """,
                (result, row) -> new ReceiptRow(
                        result.getString("id"),
                        result.getString("order_number"),
                        result.getString("buyer_name_snapshot"),
                        instant(result, "received_at"),
                        result.getString("method"),
                        result.getString("method_label"),
                        Long.toString(result.getLong("amount_received_cop")),
                        result.getString("reference")),
                from,
                to,
                size,
                offset);
        return new ReceiptsReportResponse(
                range.from(),
                range.to(),
                Long.toString(amount),
                paymentCount,
                methodBreakdown,
                pageResponse(rows, page, size, paymentCount));
    }

    public ReceivablesReportResponse receivables(ReportDateRange range, int page, int size) {
        String source = receivableSource();
        long from = range.startInclusive().toEpochMilli();
        long to = range.endExclusive().toEpochMilli();
        long orderCount = jdbc.queryForObject(
                source + " SELECT COUNT(*) FROM scoped_orders WHERE balance_due_cop > 0",
                Long.class,
                from,
                to);
        long totalBalance = jdbc.queryForObject(
                source + """
                SELECT COALESCE(SUM(balance_due_cop), 0)
                FROM scoped_orders
                WHERE balance_due_cop > 0
                """,
                Long.class,
                from,
                to);
        long offset = (long) page * size;
        List<ReceivableRow> rows = jdbc.query(
                source + """
                SELECT id, order_number, customer_id, buyer_name_snapshot, buyer_phone_snapshot,
                       placed_at, status, total_cop, total_received_cop, balance_due_cop
                FROM scoped_orders
                WHERE balance_due_cop > 0
                ORDER BY placed_at DESC, id DESC
                LIMIT ? OFFSET ?
                """,
                (result, row) -> new ReceivableRow(
                        result.getString("id"),
                        result.getString("order_number"),
                        result.getString("customer_id"),
                        result.getString("buyer_name_snapshot"),
                        result.getString("buyer_phone_snapshot"),
                        instant(result, "placed_at"),
                        result.getString("status"),
                        Long.toString(result.getLong("total_cop")),
                        Long.toString(result.getLong("total_received_cop")),
                        Long.toString(result.getLong("balance_due_cop"))),
                from,
                to,
                size,
                offset);
        return new ReceivablesReportResponse(
                range.from(),
                range.to(),
                Long.toString(totalBalance),
                orderCount,
                pageResponse(rows, page, size, orderCount));
    }

    public InventoryReportResponse inventory(int page, int size) {
        StockCounts counts = stockCounts();
        long variantCount = scalar("SELECT COUNT(*) FROM inventory");
        long offset = (long) page * size;
        List<InventoryStockRow> rows = jdbc.query(
                STOCK_SOURCE + """
                SELECT variant_id, product_name, sku, quantity_on_hand, quantity_reserved,
                       quantity_available, minimum_stock
                FROM stock
                ORDER BY product_name COLLATE NOCASE, sku
                LIMIT ? OFFSET ?
                """,
                (result, row) -> inventoryRow(
                        result.getString("variant_id"),
                        result.getString("product_name"),
                        result.getString("sku"),
                        result.getInt("quantity_on_hand"),
                        result.getInt("quantity_reserved"),
                        result.getInt("quantity_available"),
                        result.getInt("minimum_stock")),
                size,
                offset);
        return new InventoryReportResponse(
                variantCount,
                counts.lowStockVariantCount(),
                counts.outOfStockVariantCount(),
                pageResponse(rows, page, size, variantCount));
    }

    private List<DashboardOrderActivity> openOrders(ReportDateRange range) {
        return jdbc.query(
                """
                SELECT id, order_number, buyer_name_snapshot, status, placed_at, total_cop
                FROM customer_order
                WHERE placed_at >= ? AND placed_at < ?
                  AND status NOT IN ('ENTREGADO', 'CANCELADO')
                ORDER BY placed_at ASC, id ASC
                LIMIT 5
                """,
                (result, row) -> new DashboardOrderActivity(
                        result.getString("id"),
                        result.getString("order_number"),
                        result.getString("buyer_name_snapshot"),
                        result.getString("status"),
                        instant(result, "placed_at"),
                        Long.toString(result.getLong("total_cop"))),
                range.startInclusive().toEpochMilli(),
                range.endExclusive().toEpochMilli());
    }

    private List<StockAlert> stockAlerts() {
        return jdbc.query(
                STOCK_SOURCE + """
                SELECT variant_id, product_name, sku, quantity_on_hand, quantity_reserved,
                       quantity_available, minimum_stock
                FROM stock
                WHERE quantity_available <= minimum_stock
                ORDER BY quantity_available ASC, minimum_stock DESC, product_name COLLATE NOCASE
                LIMIT 5
                """,
                (result, row) -> {
                    int physical = result.getInt("quantity_on_hand");
                    int reserved = result.getInt("quantity_reserved");
                    int available = result.getInt("quantity_available");
                    int minimum = result.getInt("minimum_stock");
                    return new StockAlert(
                            result.getString("variant_id"),
                            result.getString("product_name"),
                            result.getString("sku"),
                            physical,
                            reserved,
                            available,
                            minimum,
                            stockStatus(available, minimum));
                });
    }

    private StockCounts stockCounts() {
        StockCounts counts = jdbc.queryForObject(
                STOCK_SOURCE + """
                SELECT COUNT(*) AS variant_count,
                       COALESCE(SUM(CASE WHEN quantity_available > 0
                                              AND quantity_available <= minimum_stock THEN 1 ELSE 0 END), 0)
                           AS low_stock_count,
                       COALESCE(SUM(CASE WHEN quantity_available = 0 THEN 1 ELSE 0 END), 0)
                           AS out_of_stock_count,
                       COALESCE(SUM(CASE WHEN quantity_available < 0 THEN 1 ELSE 0 END), 0)
                           AS invalid_availability_count
                FROM stock
                """,
                (result, row) -> new StockCounts(
                        result.getLong("variant_count"),
                        result.getLong("low_stock_count"),
                        result.getLong("out_of_stock_count"),
                        result.getLong("invalid_availability_count")));
        if (counts.invalidAvailabilityCount() > 0) {
            throw new IllegalStateException("Las reservas superan las existencias físicas.");
        }
        return counts;
    }

    private long receivedTotal(ReportDateRange range) {
        return scalar(
                """
                SELECT COALESCE(SUM(amount_received_cop), 0) FROM payment
                WHERE status = 'RECEIVED' AND received_at >= ? AND received_at < ?
                """,
                range.startInclusive().toEpochMilli(),
                range.endExclusive().toEpochMilli());
    }

    private long receivableTotal(ReportDateRange range) {
        Long total = jdbc.queryForObject(
                receivableSource() + """
                SELECT COALESCE(SUM(balance_due_cop), 0)
                FROM scoped_orders
                WHERE balance_due_cop > 0
                """,
                Long.class,
                range.startInclusive().toEpochMilli(),
                range.endExclusive().toEpochMilli());
        return total == null ? 0 : total;
    }

    private String receivableSource() {
        return """
                WITH received_by_order AS (
                    SELECT order_id, SUM(amount_received_cop) AS total_received_cop
                    FROM payment
                    WHERE status = 'RECEIVED'
                    GROUP BY order_id
                ),
                scoped_orders AS (
                    SELECT o.id, o.order_number, o.customer_id, o.buyer_name_snapshot,
                           o.buyer_phone_snapshot, o.placed_at, o.status, o.total_cop,
                           COALESCE(received_by_order.total_received_cop, 0) AS total_received_cop,
                           o.total_cop - COALESCE(received_by_order.total_received_cop, 0)
                               AS balance_due_cop
                    FROM customer_order o
                    LEFT JOIN received_by_order ON received_by_order.order_id = o.id
                    WHERE o.placed_at >= ? AND o.placed_at < ? AND o.status <> 'CANCELADO'
                )
                """;
    }

    private long scalar(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static <T> PageResponse<T> pageResponse(List<T> content, int page, int size, long totalElements) {
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(
                content,
                page,
                size,
                totalElements,
                totalPages,
                page == 0,
                totalPages == 0 || page >= totalPages - 1);
    }

    private static InventoryStockRow inventoryRow(
            String variantId,
            String productName,
            String sku,
            int physical,
            int reserved,
            int available,
            int minimum) {
        if (available < 0) throw new IllegalStateException("Las reservas superan las existencias físicas.");
        return new InventoryStockRow(
                variantId, productName, sku, physical, reserved, available, minimum, stockStatus(available, minimum));
    }

    private static String stockStatus(int available, int minimum) {
        if (available < 0) throw new IllegalStateException("Las reservas superan las existencias físicas.");
        if (available == 0) return "SIN_EXISTENCIAS";
        if (available <= minimum) return "BAJO";
        return "SUFICIENTE";
    }

    private static Instant instant(ResultSet result, String column) throws SQLException {
        return Instant.ofEpochMilli(result.getLong(column));
    }

    private record DashboardMetrics(
            long orderCount, long salesTotalCop, long pendingOrderCount, long inProgressOrderCount) {
    }

    private record StockCounts(
            long variantCount,
            long lowStockVariantCount,
            long outOfStockVariantCount,
            long invalidAvailabilityCount) {
    }
}
