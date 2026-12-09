package com.smartrestaurant.bff.error;

import io.grpc.Status;
import org.springframework.http.HttpStatus;

/** Translation of a gRPC status code into the closest HTTP status, for the browser. */
public final class GrpcStatusMapping {

    private GrpcStatusMapping() {
    }

    public static HttpStatus toHttpStatus(Status.Code code) {
        return switch (code) {
            case INVALID_ARGUMENT, OUT_OF_RANGE -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case ALREADY_EXISTS, FAILED_PRECONDITION, ABORTED -> HttpStatus.CONFLICT;
            case UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED;
            case PERMISSION_DENIED -> HttpStatus.FORBIDDEN;
            case RESOURCE_EXHAUSTED -> HttpStatus.TOO_MANY_REQUESTS;
            case UNIMPLEMENTED -> HttpStatus.NOT_IMPLEMENTED;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;   // Order Service (or one behind it) is down
            case DEADLINE_EXCEEDED -> HttpStatus.GATEWAY_TIMEOUT; // the client deadline expired
            default -> HttpStatus.BAD_GATEWAY;                    // INTERNAL, UNKNOWN, ... from the Order Service
        };
    }
}
