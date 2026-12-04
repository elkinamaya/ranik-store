package co.ranikstore.orders.api.dto.response;

import co.ranikstore.orders.persistence.CustomerOrder;
import co.ranikstore.payments.api.dto.response.PaymentResponse;
import co.ranikstore.payments.domain.PaymentBalance;
import co.ranikstore.payments.persistence.Payment;
import java.time.Instant;
import java.util.List;

public record CustomerOrderDetailResponse(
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
        String paymentStatus,
        String recipientNameSnapshot,
        String recipientPhoneSnapshot,
        String deliveryAddressSnapshot,
        String deliveryCitySnapshot,
        String deliveryNeighborhoodSnapshot,
        String notes,
        Instant createdAt,
        Instant updatedAt,
        List<OrderItemResponse> items,
        List<OrderStatusHistoryResponse> history,
        ShipmentResponse shipment,
        List<PaymentResponse> payments) {

    public static CustomerOrderDetailResponse from(
            CustomerOrder order,
            List<OrderItemResponse> items,
            List<OrderStatusHistoryResponse> history,
            ShipmentResponse shipment,
            PaymentBalance paymentBalance,
            List<Payment> payments) {
        return new CustomerOrderDetailResponse(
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
                paymentBalance.status().name(),
                order.getRecipientNameSnapshot(),
                order.getRecipientPhoneSnapshot(),
                order.getDeliveryAddressSnapshot(),
                order.getDeliveryCitySnapshot(),
                order.getDeliveryNeighborhoodSnapshot(),
                order.getNotes(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                items,
                history,
                shipment,
                payments.stream().map(PaymentResponse::from).toList());
    }
}
