package com.smartrestaurant.order.client;

/**
 * Outcome of a payment request, independent from the SOAP classes.
 * deferred = true means the Payment Service could not be reached (fallback): the payment must be retried later.
 */
public record PaymentResult(String transactionId, boolean approved, String message, boolean deferred) {

    public PaymentResult(String transactionId, boolean approved, String message) {
        this(transactionId, approved, message, false);
    }

    public static PaymentResult deferred(String message) {
        return new PaymentResult(null, false, message, true);
    }
}
