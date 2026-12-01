package co.ranikstore.orders.domain;

public enum ShipmentStatus {
    PENDING,
    IN_TRANSIT,
    DELIVERED,
    INCIDENT,
    READY_FOR_PICKUP,
    PICKED_UP,
    CANCELLED
}
