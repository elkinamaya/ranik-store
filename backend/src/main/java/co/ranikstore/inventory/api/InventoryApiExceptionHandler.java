package co.ranikstore.inventory.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.inventory.service.InsufficientInventoryException;
import co.ranikstore.inventory.service.InsufficientAvailableInventoryException;
import co.ranikstore.inventory.service.InvalidInventoryMovementException;
import co.ranikstore.inventory.service.InventoryNotFoundException;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InventoryApiExceptionHandler {

    @ExceptionHandler(InventoryNotFoundException.class)
    ResponseEntity<ApiErrorResponse> notFound(InventoryNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, "INVENTORY_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InsufficientInventoryException.class)
    ResponseEntity<ApiErrorResponse> insufficient(InsufficientInventoryException exception) {
        return error(HttpStatus.CONFLICT, "INSUFFICIENT_INVENTORY", exception.getMessage());
    }

    @ExceptionHandler(InsufficientAvailableInventoryException.class)
    ResponseEntity<ApiErrorResponse> insufficientAvailable(InsufficientAvailableInventoryException exception) {
        return error(HttpStatus.CONFLICT, "INSUFFICIENT_AVAILABLE_INVENTORY", exception.getMessage());
    }

    @ExceptionHandler(InvalidInventoryMovementException.class)
    ResponseEntity<ApiErrorResponse> invalid(InvalidInventoryMovementException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_INVENTORY_MOVEMENT", exception.getMessage());
    }

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, Map.of(), Instant.now()));
    }
}
