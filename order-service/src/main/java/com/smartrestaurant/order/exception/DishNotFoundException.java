package com.smartrestaurant.order.exception;

/** Unknown dish -> gRPC NOT_FOUND. */
public class DishNotFoundException extends RuntimeException {
    public DishNotFoundException(String message) {
        super(message);
    }
}
