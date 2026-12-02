package co.ranikstore.backup.api;

import co.ranikstore.backup.service.BackupException;
import co.ranikstore.catalog.api.dto.response.ApiErrorResponse;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class BackupApiExceptionHandler {

    @ExceptionHandler(BackupException.class)
    ResponseEntity<ApiErrorResponse> backupFailed(BackupException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse(
                        "BACKUP_OPERATION_FAILED",
                        exception.getMessage(),
                        Map.of(),
                        Instant.now()));
    }
}
