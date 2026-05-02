package com.sporty.eventtracker.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Consistent error envelope returned by {@link GlobalExceptionHandler}.
 * <p>
 * Shape is intentionally simple — closer to RFC 7807 problem-details than
 * Spring's default error attributes, but without dragging in {@code ProblemDetail}.
 * Consumers get a stable {@code timestamp / status / error / message / path}
 * shape, plus an optional {@code fieldErrors} array when validation fails so
 * clients can surface per-field messages.
 * <p>
 * {@code @JsonInclude(NON_EMPTY)} drops {@code fieldErrors} from the JSON
 * output when it's an empty list — most error paths don't have field-level
 * details (e.g., JSON parse failures), and an empty array on those responses
 * was confusing to API consumers. Validation errors still include the array
 * because it has entries.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldError> fieldErrors
) {

    public record FieldError(String field, String message) {
    }

    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(Instant.now(), status, error, message, path, List.of());
    }
}
