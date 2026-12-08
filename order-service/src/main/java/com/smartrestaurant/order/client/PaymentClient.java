package com.smartrestaurant.order.client;

import com.smartrestaurant.order.client.soap.ProcessPaymentRequest;
import com.smartrestaurant.order.client.soap.ProcessPaymentResponse;
import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.smartrestaurant.order.exception.PaymentFaultException;
import com.smartrestaurant.order.model.PaymentMethod;
import org.springframework.stereotype.Component;
import org.springframework.ws.client.WebServiceClientException;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.client.SoapFaultClientException;

import java.math.BigDecimal;

/** SOAP client of the Payment Service (inter-service call no. 2: gRPC service -> SOAP service). */
@Component
public class PaymentClient {

    private final WebServiceTemplate template;

    public PaymentClient(WebServiceTemplate paymentWebServiceTemplate) {
        this.template = paymentWebServiceTemplate;
    }

    public PaymentResult process(Long orderId, String customerId, BigDecimal amount,
                                 String currency, PaymentMethod method) {
        ProcessPaymentRequest request =
                new ProcessPaymentRequest(orderId, customerId, amount, currency, method.name());
        try {
            ProcessPaymentResponse response = (ProcessPaymentResponse) template.marshalSendAndReceive(request);
            if (response == null) {
                throw new DownstreamUnavailableException("payment-service",
                        new IllegalStateException("empty SOAP response"));
            }
            return new PaymentResult(response.getTransactionId(),
                    "APPROVED".equals(response.getStatus()), response.getMessage());
        } catch (SoapFaultClientException e) {
            throw new PaymentFaultException(e.getFaultStringOrReason());
        } catch (WebServiceClientException e) {
            // connection refused, timeout, HTTP error...
            throw new DownstreamUnavailableException("payment-service", e);
        }
    }
}
