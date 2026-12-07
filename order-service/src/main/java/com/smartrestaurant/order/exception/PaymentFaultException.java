package com.smartrestaurant.order.exception;

/** The Payment Service answered with a SOAP Fault (for example INVALID_AMOUNT). */
public class PaymentFaultException extends RuntimeException {
    public PaymentFaultException(String message) {
        super(message);
    }
}
