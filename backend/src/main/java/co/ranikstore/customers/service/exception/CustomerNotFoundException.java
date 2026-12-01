package co.ranikstore.customers.service.exception;

public final class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(String id) {
        super("Cliente no encontrado: " + id);
    }
}
