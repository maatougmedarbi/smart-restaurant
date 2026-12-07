package com.smartrestaurant.order.exception;

/** Bad input from the client -> gRPC INVALID_ARGUMENT. */
public class InvalidOrderException extends RuntimeException {
    public InvalidOrderException(String message) {
        super(message);
    }
}
