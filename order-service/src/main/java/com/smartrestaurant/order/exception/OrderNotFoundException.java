package com.smartrestaurant.order.exception;

/** Unknown order -> gRPC NOT_FOUND. */
public class OrderNotFoundException extends RuntimeException {
    public OrderNotFoundException(String message) {
        super(message);
    }
}
