package co.ranikstore.orders.api.dto.response;

import co.ranikstore.orders.persistence.Shipment;
import java.time.Instant;

public record ShipmentResponse(
        String id,
        String orderId,
        String status,
        String carrierName,
        String trackingNumber,
        Instant shippedAt,
        Instant deliveredAt,
        String pickedUpBy,
        String notes,
        Instant createdAt,
        Instant updatedAt) {

    public static ShipmentResponse from(Shipment shipment) {
        return new ShipmentResponse(
                shipment.getId(),
                shipment.getOrder().getId(),
                shipment.getStatus().name(),
                shipment.getCarrierName(),
                shipment.getTrackingNumber(),
                shipment.getShippedAt(),
                shipment.getDeliveredAt(),
                shipment.getPickedUpBy(),
                shipment.getNotes(),
                shipment.getCreatedAt(),
                shipment.getUpdatedAt());
    }
}
