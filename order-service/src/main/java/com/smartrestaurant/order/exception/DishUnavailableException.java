package com.smartrestaurant.order.exception;

/** Dish currently unavailable -> gRPC FAILED_PRECONDITION. */
public class DishUnavailableException extends RuntimeException {
    public DishUnavailableException(String message) {
        super(message);
    }
}
