package com.smartrestaurant.restaurant.exception;

import java.time.Instant;
import java.util.List;

/**
 * The single error format of the API (every 4xx/5xx response uses it):
 * { "timestamp", "status", "error", "message", "path", "fieldErrors": [ { "field", "message" } ] }
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldErrorDetail> fieldErrors
) {

    public record FieldErrorDetail(String field, String message) {
    }
}
