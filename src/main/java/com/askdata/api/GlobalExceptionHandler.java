package com.askdata.api;

import java.time.Instant;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.askdata.api.dto.ErrorResponse;
import com.askdata.exception.ModelUnavailableException;
import com.askdata.exception.QueryExecutionException;
import com.askdata.exception.SqlGenerationException;
import com.askdata.exception.UnsafeSqlException;

import jakarta.servlet.http.HttpServletRequest;

/** Turns exceptions into the same small JSON error shape (see {@link ErrorResponse}). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(UnsafeSqlException.class)
    public ResponseEntity<ErrorResponse> unsafeSql(UnsafeSqlException e, HttpServletRequest req) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "SQL_REJECTED", e.getMessage(), e.getSql(), req);
    }

    @ExceptionHandler(QueryExecutionException.class)
    public ResponseEntity<ErrorResponse> executionFailed(QueryExecutionException e, HttpServletRequest req) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "SQL_EXECUTION_FAILED", e.getMessage(), e.getSql(), req);
    }

    @ExceptionHandler(SqlGenerationException.class)
    public ResponseEntity<ErrorResponse> generationFailed(SqlGenerationException e, HttpServletRequest req) {
        return build(HttpStatus.BAD_GATEWAY, "GENERATION_FAILED", e.getMessage(), null, req);
    }

    @ExceptionHandler(ModelUnavailableException.class)
    public ResponseEntity<ErrorResponse> modelUnavailable(ModelUnavailableException e, HttpServletRequest req) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "MODEL_UNAVAILABLE", e.getMessage(), null, req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> invalidBody(MethodArgumentNotValidException e, HttpServletRequest req) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message, null, req);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> unreadableBody(HttpMessageNotReadableException e, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Request body must be JSON like {\"question\": \"...\"}", null, req);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception e, HttpServletRequest req) {
        // Spring MVC's own errors (404 unknown path, 405 wrong method, 415 wrong content type)
        // already know their HTTP status.
        if (e instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatus status = HttpStatus.valueOf(springError.getStatusCode().value());
            return build(status, status.name(), e.getMessage(), null, req);
        }
        log.error("Unexpected error on {}", req.getRequestURI(), e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Unexpected server error, see the service log", null, req);
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message,
                                                       String sql, HttpServletRequest req) {
        ErrorResponse body = new ErrorResponse(Instant.now(), status.value(), error, message, sql,
                req.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }
}
