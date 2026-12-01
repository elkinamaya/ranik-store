package co.ranikstore.documents.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.documents.rendering.PdfGenerationException;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DocumentsApiExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(DocumentsApiExceptionHandler.class);

    @ExceptionHandler(PdfGenerationException.class)
    ResponseEntity<ApiErrorResponse> generationFailed(PdfGenerationException exception) {
        logger.error("No se pudo generar un comprobante PDF.", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiErrorResponse(
                        "DOCUMENT_GENERATION_FAILED",
                        "No fue posible generar el comprobante PDF.",
                        Map.of(),
                        Instant.now()));
    }
}
