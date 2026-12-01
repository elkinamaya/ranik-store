package co.ranikstore.reports.api.dto.response;

import java.time.Instant;

public record DashboardOrderActivity(
        String id,
        String orderNumber,
        String buyerNameSnapshot,
        String status,
        Instant placedAt,
        String totalCop) {
}
