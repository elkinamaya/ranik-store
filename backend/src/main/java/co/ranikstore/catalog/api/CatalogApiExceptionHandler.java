package co.ranikstore.catalog.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.catalog.service.exception.CatalogOperationNotAllowedException;
import co.ranikstore.catalog.service.exception.CatalogResourceNotFoundException;
import co.ranikstore.catalog.service.exception.DuplicateCategoryNameException;
import co.ranikstore.catalog.service.exception.DuplicateSkuException;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class CatalogApiExceptionHandler {

    @ExceptionHandler(CatalogResourceNotFoundException.class)
    ResponseEntity<ApiErrorResponse> notFound(CatalogResourceNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(InvalidCatalogDataException.class)
    ResponseEntity<ApiErrorResponse> invalid(InvalidCatalogDataException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage(), Map.of());
    }

    @ExceptionHandler({DuplicateCategoryNameException.class, DuplicateSkuException.class})
    ResponseEntity<ApiErrorResponse> duplicate(RuntimeException exception) {
        return error(HttpStatus.CONFLICT, "RESOURCE_CONFLICT", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(CatalogOperationNotAllowedException.class)
    ResponseEntity<ApiErrorResponse> operationNotAllowed(CatalogOperationNotAllowedException exception) {
        return error(HttpStatus.CONFLICT, "OPERATION_NOT_ALLOWED", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> beanValidation(MethodArgumentNotValidException exception) {
        Map<String, String> details = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(field ->
                details.putIfAbsent(field.getField(), field.getDefaultMessage()));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Uno o más campos no son válidos.", details);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, ConstraintViolationException.class})
    ResponseEntity<ApiErrorResponse> malformed(Exception ignored) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "La solicitud tiene un formato inválido.", Map.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> methodNotAllowed(HttpRequestMethodNotSupportedException ignored) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "El método HTTP no está permitido para este recurso.", Map.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiErrorResponse> noResource(NoResourceFoundException ignored) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "El recurso solicitado no existe.", Map.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> unexpected(Exception ignored, HttpServletRequest request) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Ocurrió un error interno al procesar la solicitud.", Map.of());
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status, String code, String message, Map<String, String> details) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, details, Instant.now()));
    }
}
