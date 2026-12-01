package co.ranikstore.orders.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.orders.service.exception.InvalidOrderDataException;
import co.ranikstore.orders.service.exception.OrderNotFoundException;
import co.ranikstore.orders.service.exception.OrderRuleViolationException;
import co.ranikstore.orders.service.exception.ShipmentNotFoundException;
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
public class OrderApiExceptionHandler {

    @ExceptionHandler({OrderNotFoundException.class, ShipmentNotFoundException.class})
    ResponseEntity<ApiErrorResponse> notFound(RuntimeException exception) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InvalidOrderDataException.class)
    ResponseEntity<ApiErrorResponse> invalid(InvalidOrderDataException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(OrderRuleViolationException.class)
    ResponseEntity<ApiErrorResponse> conflict(OrderRuleViolationException exception) {
        return error(HttpStatus.CONFLICT, "OPERATION_NOT_ALLOWED", exception.getMessage());
    }

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, Map.of(), Instant.now()));
    }
}
