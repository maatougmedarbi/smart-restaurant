package com.smartrestaurant.payment.endpoint;

import com.smartrestaurant.payment.generated.ProcessPaymentResponse;
import com.smartrestaurant.payment.generated.VerifyPaymentResponse;
import com.smartrestaurant.payment.model.Payment;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.Instant;

/**
 * Converts the stored Payment entity into the XSD-generated response classes.
 * xs:dateTime is represented in JAXB by XMLGregorianCalendar.
 */
final class PaymentMapper {

    private static final DatatypeFactory DATATYPE_FACTORY = createDatatypeFactory();

    private PaymentMapper() {
    }

    static ProcessPaymentResponse toProcessResponse(Payment payment) {
        ProcessPaymentResponse response = new ProcessPaymentResponse();
        response.setTransactionId(payment.getTransactionId());
        response.setOrderId(payment.getOrderId());
        response.setStatus(payment.getStatus());
        response.setMessage(payment.getMessage());
        response.setProcessedAt(toXmlDateTime(payment.getProcessedAt()));
        return response;
    }

    static VerifyPaymentResponse toVerifyResponse(Payment payment) {
        VerifyPaymentResponse response = new VerifyPaymentResponse();
        response.setTransactionId(payment.getTransactionId());
        response.setOrderId(payment.getOrderId());
        response.setStatus(payment.getStatus());
        response.setAmount(payment.getAmount());
        response.setCurrency(payment.getCurrency());
        response.setProcessedAt(toXmlDateTime(payment.getProcessedAt()));
        return response;
    }

    /** 2026-12-07T13:52:24.123Z (UTC, ISO-8601) */
    static XMLGregorianCalendar toXmlDateTime(Instant instant) {
        return DATATYPE_FACTORY.newXMLGregorianCalendar(instant.toString());
    }

    private static DatatypeFactory createDatatypeFactory() {
        try {
            return DatatypeFactory.newInstance();
        } catch (DatatypeConfigurationException ex) {
            throw new IllegalStateException("Cannot create the XML DatatypeFactory", ex);
        }
    }
}
