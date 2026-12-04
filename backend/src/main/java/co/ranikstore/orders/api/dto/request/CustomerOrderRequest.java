package co.ranikstore.orders.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import co.ranikstore.orders.service.CustomerOrderService.OrderData;
import co.ranikstore.orders.service.CustomerOrderService.OrderLineData;

public record CustomerOrderRequest(
        @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                String customerId,
        @Size(max = 160) String buyerName,
        @Size(max = 40)
                @Pattern(regexp = "(?U)\\+?[0-9][0-9\\s().-]*")
                String buyerPhone,
        @NotBlank @Pattern(regexp = "WHATSAPP|PRESENCIAL") String channel,
        @NotBlank @Pattern(regexp = "HOME|PICKUP") String deliveryMode,
        @NotNull @PositiveOrZero Long shippingCop,
        @Size(max = 160) String recipientName,
        @Size(max = 40)
                @Pattern(regexp = "(?U)\\+?[0-9][0-9\\s().-]*")
                String recipientPhone,
        @Size(max = 1000) String deliveryAddress,
        @Size(max = 160) String deliveryCity,
        @Size(max = 160) String deliveryNeighborhood,
        String notes,
        @NotEmpty List<@Valid OrderItemRequest> items) {

    public OrderData toServiceData() {
        return new OrderData(
                customerId,
                buyerName,
                buyerPhone,
                channel,
                deliveryMode,
                shippingCop,
                recipientName,
                recipientPhone,
                deliveryAddress,
                deliveryCity,
                deliveryNeighborhood,
                notes,
                items == null ? null : items.stream()
                        .map(item -> new OrderLineData(item.variantId(), item.quantity()))
                        .toList());
    }
}
