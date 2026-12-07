package com.smartrestaurant.order.exception;

/** Another service (Restaurant, Payment) is down or too slow -> gRPC UNAVAILABLE. */
public class DownstreamUnavailableException extends RuntimeException {
    public DownstreamUnavailableException(String service, Throwable cause) {
        super(service + " is unavailable", cause);
    }
}
