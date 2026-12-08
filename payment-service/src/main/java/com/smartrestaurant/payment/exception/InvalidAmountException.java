package com.smartrestaurant.payment.exception;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * amount <= 0. Turned by Spring WS into a SOAP Fault with faultcode Client
 * and faultstring "INVALID_AMOUNT: ...".
 */
@SoapFault(faultCode = FaultCode.CLIENT)
public class InvalidAmountException extends PaymentFaultException {

    public InvalidAmountException(String message) {
        super("INVALID_AMOUNT", message);
    }
}
