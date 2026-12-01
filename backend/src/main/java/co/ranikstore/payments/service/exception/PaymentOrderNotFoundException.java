package co.ranikstore.payments.service.exception;

public final class PaymentOrderNotFoundException extends RuntimeException {
    public PaymentOrderNotFoundException(String id) {
        super("No se encontró el pedido " + id + ".");
    }
}
