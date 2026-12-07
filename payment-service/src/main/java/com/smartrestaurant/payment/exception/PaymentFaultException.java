package com.smartrestaurant.payment.exception;

/**
 * Base class of the business errors that become SOAP Faults.
 * The message always starts with the error code, then a colon, then a readable text,
 * for example "INVALID_AMOUNT: amount must be greater than 0".
 * That message is used as the SOAP faultstring, so the Order Service can read the code.
 */
public abstract class PaymentFaultException extends RuntimeException {

    private final String code;

    protected PaymentFaultException(String code, String message) {
        super(code + ": " + message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
