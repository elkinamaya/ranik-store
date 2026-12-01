package co.ranikstore.orders.service.exception;

public final class InvalidOrderDataException extends RuntimeException {

    public InvalidOrderDataException(String message) {
        super(message);
    }
}
