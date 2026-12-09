package com.smartrestaurant.bff.error;

/** The browser sent something the BFF cannot translate into a gRPC request (answered with 400). */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
