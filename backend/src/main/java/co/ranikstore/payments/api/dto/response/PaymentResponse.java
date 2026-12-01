package co.ranikstore.payments.api.dto.response;

import co.ranikstore.payments.persistence.Payment;
import java.time.Instant;

public record PaymentResponse(
        String id,
        String orderId,
        String method,
        String methodLabel,
        Long amountReceivedCop,
        Instant receivedAt,
        String reference,
        String status,
        String voidReason,
        Instant voidedAt,
        String notes,
        Instant createdAt,
        int version) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrder().getId(),
                payment.getMethod().name(),
                payment.getMethodLabel(),
                payment.getAmountReceivedCop(),
                payment.getReceivedAt(),
                payment.getReference(),
                payment.getStatus().name(),
                payment.getVoidReason(),
                payment.getVoidedAt(),
                payment.getNotes(),
                payment.getCreatedAt(),
                payment.getVersion());
    }
}
