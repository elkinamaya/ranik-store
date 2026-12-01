package co.ranikstore.orders.api.dto.response;

import co.ranikstore.orders.persistence.CustomerOrder;
import co.ranikstore.payments.domain.PaymentBalance;
import java.time.Instant;

public record CustomerOrderSummaryResponse(
        String id,
        String orderNumber,
        String customerId,
        String buyerNameSnapshot,
        String buyerPhoneSnapshot,
        String status,
        String channel,
        String deliveryMode,
        Instant placedAt,
        Long subtotalCop,
        Long shippingCop,
        Long totalCop,
        Long totalReceivedCop,
        Long balanceDueCop,
        String paymentStatus) {

    public static CustomerOrderSummaryResponse from(CustomerOrder order, PaymentBalance paymentBalance) {
        return new CustomerOrderSummaryResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getCustomer() == null ? null : order.getCustomer().getId(),
                order.getBuyerNameSnapshot(),
                order.getBuyerPhoneSnapshot(),
                order.getStatus().name(),
                order.getChannel().name(),
                order.getDeliveryMode().name(),
                order.getPlacedAt(),
                order.getSubtotalCop(),
                order.getShippingCop(),
                order.getTotalCop(),
                paymentBalance.totalReceivedCop(),
                paymentBalance.balanceDueCop(),
                paymentBalance.status().name());
    }
}
