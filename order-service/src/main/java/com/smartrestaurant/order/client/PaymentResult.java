package com.smartrestaurant.order.client;

/** Outcome of a payment request, independent from the SOAP classes. */
public record PaymentResult(String transactionId, boolean approved, String message) {
}
