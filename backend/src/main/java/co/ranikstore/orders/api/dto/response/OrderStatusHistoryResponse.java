package co.ranikstore.orders.api.dto.response;

import co.ranikstore.orders.persistence.OrderStatusHistory;
import java.time.Instant;

public record OrderStatusHistoryResponse(
        String id,
        String fromStatus,
        String toStatus,
        Instant occurredAt,
        String reason,
        String source) {

    public static OrderStatusHistoryResponse from(OrderStatusHistory history) {
        return new OrderStatusHistoryResponse(
                history.getId(),
                history.getFromStatus() == null ? null : history.getFromStatus().name(),
                history.getToStatus().name(),
                history.getOccurredAt(),
                history.getReason(),
                history.getSource());
    }
}
