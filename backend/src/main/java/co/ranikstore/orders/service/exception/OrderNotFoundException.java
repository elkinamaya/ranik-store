package co.ranikstore.orders.service.exception;

public final class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(String id) {
        super("Pedido no encontrado: " + id);
    }
}
