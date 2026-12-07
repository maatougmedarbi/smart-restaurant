package com.smartrestaurant.order.exception;

/** Forbidden status change -> gRPC FAILED_PRECONDITION. */
public class InvalidStatusTransitionException extends RuntimeException {
    public InvalidStatusTransitionException(String message) {
        super(message);
    }
}
