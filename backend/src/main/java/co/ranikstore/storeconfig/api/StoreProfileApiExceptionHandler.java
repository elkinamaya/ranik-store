package co.ranikstore.storeconfig.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.storeconfig.service.InvalidStoreProfileDataException;
import co.ranikstore.storeconfig.service.StoreLogoNotFoundException;
import co.ranikstore.storeconfig.service.StoreLogoStorageException;
import java.time.Instant;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class StoreProfileApiExceptionHandler {

    @ExceptionHandler(StoreLogoNotFoundException.class)
    ResponseEntity<ApiErrorResponse> notFound(StoreLogoNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", exception.getMessage(), Map.of());
    }

    @ExceptionHandler({InvalidStoreProfileDataException.class, MethodArgumentNotValidException.class})
    ResponseEntity<ApiErrorResponse> invalid(Exception exception) {
        Map<String, String> details = exception instanceof MethodArgumentNotValidException validation
                ? validation.getBindingResult().getFieldErrors().stream().collect(
                        java.util.stream.Collectors.toMap(
                                error -> error.getField(),
                                error -> error.getDefaultMessage() == null ? "Valor no válido." : error.getDefaultMessage(),
                                (first, ignored) -> first))
                : Map.of();
        String message = exception instanceof InvalidStoreProfileDataException
                ? exception.getMessage()
                : "Uno o más campos no son válidos.";
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message, details);
    }

    @ExceptionHandler(StoreLogoStorageException.class)
    ResponseEntity<ApiErrorResponse> storage(StoreLogoStorageException exception) {
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "STORE_PROFILE_STORAGE_ERROR",
                "No fue posible acceder al almacenamiento local del perfil.",
                Map.of());
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status, String code, String message, Map<String, String> details) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, details, Instant.now()));
    }
}
