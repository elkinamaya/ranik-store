package co.ranikstore.payments.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.payments.service.exception.InvalidPaymentDataException;
import co.ranikstore.payments.service.exception.PaymentNotFoundException;
import co.ranikstore.payments.service.exception.PaymentOrderNotFoundException;
import co.ranikstore.payments.service.exception.PaymentRuleViolationException;
import java.time.Instant;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PaymentApiExceptionHandler {

    @ExceptionHandler({PaymentNotFoundException.class, PaymentOrderNotFoundException.class})
    ResponseEntity<ApiErrorResponse> notFound(RuntimeException exception) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InvalidPaymentDataException.class)
    ResponseEntity<ApiErrorResponse> invalid(InvalidPaymentDataException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(PaymentRuleViolationException.class)
    ResponseEntity<ApiErrorResponse> conflict(PaymentRuleViolationException exception) {
        return error(HttpStatus.CONFLICT, "OPERATION_NOT_ALLOWED", exception.getMessage());
    }

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, Map.of(), Instant.now()));
    }
}
