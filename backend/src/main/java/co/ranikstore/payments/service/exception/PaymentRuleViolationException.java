package co.ranikstore.payments.service.exception;

public final class PaymentRuleViolationException extends RuntimeException {
    public PaymentRuleViolationException(String message) {
        super(message);
    }
}
