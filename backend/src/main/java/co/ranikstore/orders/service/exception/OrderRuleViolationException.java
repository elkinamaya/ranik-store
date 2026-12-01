package co.ranikstore.orders.service.exception;

public final class OrderRuleViolationException extends RuntimeException {

    public OrderRuleViolationException(String message) {
        super(message);
    }
}
