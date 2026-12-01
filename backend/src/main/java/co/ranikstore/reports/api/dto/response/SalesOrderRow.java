package co.ranikstore.reports.api.dto.response;

import java.time.Instant;

public record SalesOrderRow(
        String id,
        String orderNumber,
        Instant placedAt,
        String buyerNameSnapshot,
        String status,
        String channel,
        String totalCop) {
}
