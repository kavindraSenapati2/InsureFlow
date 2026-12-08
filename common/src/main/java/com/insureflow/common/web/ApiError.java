package com.insureflow.common.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Map;

/**
 * Standardized JSON error payload returned by all InsureFlow services.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        String correlationId,
        Map<String, String> validationErrors
) {
    public static ApiError of(int status, String error, String message, String path, String correlationId) {
        return new ApiError(Instant.now(), status, error, message, path, correlationId, null);
    }

    public static ApiError validation(String message, String path, String correlationId, Map<String, String> validationErrors) {
        return new ApiError(Instant.now(), 400, "Bad Request", message, path, correlationId, validationErrors);
    }
}
