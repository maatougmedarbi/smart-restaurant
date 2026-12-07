package com.smartrestaurant.payment.endpoint;

import com.smartrestaurant.payment.config.WebServiceConfig;
import com.smartrestaurant.payment.generated.ProcessPaymentRequest;
import com.smartrestaurant.payment.generated.ProcessPaymentResponse;
import com.smartrestaurant.payment.generated.VerifyPaymentRequest;
import com.smartrestaurant.payment.generated.VerifyPaymentResponse;
import com.smartrestaurant.payment.model.Payment;
import com.smartrestaurant.payment.service.PaymentService;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;

/**
 * The SOAP endpoint: the equivalent of a REST controller for Spring WS.
 * Each method is chosen by the root element of the SOAP Body (namespace + local name)
 * and works with the JAXB classes generated from the XSD.
 */
@Endpoint
public class PaymentEndpoint {

    private final PaymentService paymentService;

    public PaymentEndpoint(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PayloadRoot(namespace = WebServiceConfig.NAMESPACE_URI, localPart = "ProcessPaymentRequest")
    @ResponsePayload
    public ProcessPaymentResponse processPayment(@RequestPayload ProcessPaymentRequest request) {
        Payment payment = paymentService.processPayment(request);
        return PaymentMapper.toProcessResponse(payment);
    }

    @PayloadRoot(namespace = WebServiceConfig.NAMESPACE_URI, localPart = "VerifyPaymentRequest")
    @ResponsePayload
    public VerifyPaymentResponse verifyPayment(@RequestPayload VerifyPaymentRequest request) {
        Payment payment = paymentService.verifyPayment(request.getTransactionId());
        return PaymentMapper.toVerifyResponse(payment);
    }
}
