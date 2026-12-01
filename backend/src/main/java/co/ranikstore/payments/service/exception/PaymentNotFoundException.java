package co.ranikstore.payments.service.exception;

public final class PaymentNotFoundException extends RuntimeException {
    public PaymentNotFoundException(String id) {
        super("No se encontró el pago " + id + ".");
    }
}
