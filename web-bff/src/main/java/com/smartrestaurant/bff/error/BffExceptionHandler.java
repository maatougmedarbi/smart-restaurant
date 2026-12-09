package com.smartrestaurant.bff.error;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;

/**
 * Centralised error handling: every error is the same JSON. For a gRPC error, grpcStatus keeps the original
 * gRPC code (e.g. FAILED_PRECONDITION) next to the HTTP status it was translated to (409).
 */
@RestControllerAdvice
public class BffExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(BffExceptionHandler.class);

    public record ErrorBody(String timestamp, int status, String error, String message, String grpcStatus,
                            String path) {
    }

    @ExceptionHandler(StatusRuntimeException.class)
    public ResponseEntity<ErrorBody> grpcError(StatusRuntimeException e, HttpServletRequest request) {
        Status status = e.getStatus();
        HttpStatus http = GrpcStatusMapping.toHttpStatus(status.getCode());
        if (http.is5xxServerError()) {
            log.warn("gRPC call failed: {} {}", status.getCode(), status.getDescription());
        }
        String message = status.getDescription() != null ? status.getDescription() : status.getCode().name();
        return body(http, message, status.getCode().name(), request);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorBody> invalid(InvalidRequestException e, HttpServletRequest request) {
        return body(HttpStatus.BAD_REQUEST, e.getMessage(), null, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorBody> unreadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        return body(HttpStatus.BAD_REQUEST, "malformed JSON body", null, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorBody> typeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return body(HttpStatus.BAD_REQUEST, e.getName() + " has an invalid value", null, request);
    }

    private static ResponseEntity<ErrorBody> body(HttpStatus http, String message, String grpcStatus,
                                                  HttpServletRequest request) {
        return ResponseEntity.status(http).body(new ErrorBody(Instant.now().toString(), http.value(),
                http.getReasonPhrase(), message, grpcStatus, request.getRequestURI()));
    }
}
