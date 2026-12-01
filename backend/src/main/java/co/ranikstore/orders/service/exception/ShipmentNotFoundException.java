package co.ranikstore.orders.service.exception;

public final class ShipmentNotFoundException extends RuntimeException {

    public ShipmentNotFoundException(String id) {
        super("Envío no encontrado: " + id);
    }
}
