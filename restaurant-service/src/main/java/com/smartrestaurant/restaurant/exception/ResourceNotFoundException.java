package com.smartrestaurant.restaurant.exception;

/**
 * Thrown by the service layer when a restaurant or a dish does not exist.
 * Turned into a 404 JSON error by GlobalExceptionHandler.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String resource, Long id) {
        super(resource + " with id " + id + " not found");
    }
}
