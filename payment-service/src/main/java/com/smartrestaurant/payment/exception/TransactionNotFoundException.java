package com.smartrestaurant.payment.exception;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * VerifyPayment with an unknown transactionId -> SOAP Client fault "TRANSACTION_NOT_FOUND: ...".
 */
@SoapFault(faultCode = FaultCode.CLIENT)
public class TransactionNotFoundException extends PaymentFaultException {

    public TransactionNotFoundException(String transactionId) {
        super("TRANSACTION_NOT_FOUND", "no payment with transactionId " + transactionId);
    }
}
