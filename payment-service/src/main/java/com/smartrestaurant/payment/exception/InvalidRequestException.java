package com.smartrestaurant.payment.exception;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * Blank customerId or currency that is not 3 letters -> SOAP Client fault "INVALID_REQUEST: ...".
 */
@SoapFault(faultCode = FaultCode.CLIENT)
public class InvalidRequestException extends PaymentFaultException {

    public InvalidRequestException(String message) {
        super("INVALID_REQUEST", message);
    }
}
