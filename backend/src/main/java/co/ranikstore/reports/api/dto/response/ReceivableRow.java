package co.ranikstore.reports.api.dto.response;

import java.time.Instant;

public record ReceivableRow(
        String id,
        String orderNumber,
        String customerId,
        String buyerNameSnapshot,
        String buyerPhoneSnapshot,
        Instant placedAt,
        String status,
        String totalCop,
        String totalReceivedCop,
        String balanceDueCop) {
}
