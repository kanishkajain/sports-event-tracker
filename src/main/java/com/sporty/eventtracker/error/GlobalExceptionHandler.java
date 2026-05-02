package com.sporty.eventtracker.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

/**
 * Centralized exception handling so every error response shares the
 * same {@link ApiError} envelope.
 * <p>
 * Without this, validation failures, malformed JSON and unexpected exceptions
 * each surface with a different default Spring body, which makes the API
 * harder to consume and harder to log against.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Bean validation failures from {@code @Valid} on the request body.
     * Surfaces every offending field so clients can show per-field hints.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex,
                                                     HttpServletRequest req) {
        List<ApiError.FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiError.FieldError(fe.getField(), fe.getDefaultMessage()))
                .toList();
        log.warn("Validation failed on {}: {}", req.getRequestURI(), fields);
        ApiError body = new ApiError(
                java.time.Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Validation failed",
                req.getRequestURI(),
                fields
        );
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * JSON deserialization errors — including {@code IllegalArgumentException}
     * thrown from {@code EventStatus.fromJson} when the {@code status} value
     * is not recognised. Spring wraps those in {@code HttpMessageNotReadableException}.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex,
                                                     HttpServletRequest req) {
        Throwable cause = ex.getMostSpecificCause();
        String msg = cause != null && cause.getMessage() != null ? cause.getMessage() : "Malformed request body";
        log.warn("Malformed request on {}: {}", req.getRequestURI(), msg);
        return ResponseEntity.badRequest().body(
                ApiError.of(HttpStatus.BAD_REQUEST.value(),
                        HttpStatus.BAD_REQUEST.getReasonPhrase(),
                        msg,
                        req.getRequestURI()));
    }

    /**
     * Last-resort handler. Anything we didn't anticipate gets a 500 with a
     * sanitized message — full stack still lands in the logs for ops.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleAny(Exception ex, HttpServletRequest req) {
        log.error("Unhandled exception on {}", req.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                ApiError.of(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                        HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                        "Unexpected error",
                        req.getRequestURI()));
    }
}
