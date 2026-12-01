package co.ranikstore.reports.api;

import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import co.ranikstore.reports.service.exception.InvalidReportPageException;
import co.ranikstore.reports.service.exception.InvalidReportRequestException;
import java.time.Instant;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ReportsApiExceptionHandler {

    @ExceptionHandler({InvalidReportPageException.class, InvalidReportRequestException.class})
    ResponseEntity<ApiErrorResponse> invalidRequest(RuntimeException exception) {
        return ResponseEntity.badRequest().body(new ApiErrorResponse(
                "INVALID_REQUEST",
                exception.getMessage(),
                Map.of(),
                Instant.now()));
    }
}
