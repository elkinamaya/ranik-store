package co.ranikstore.reports.api.dto.response;

import java.time.Instant;

public record ReceiptRow(
        String id,
        String orderNumber,
        String buyerNameSnapshot,
        Instant receivedAt,
        String method,
        String methodLabel,
        String amountReceivedCop,
        String reference) {
}
