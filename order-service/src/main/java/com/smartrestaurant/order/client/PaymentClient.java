package com.smartrestaurant.order.client;

import com.smartrestaurant.order.client.soap.ProcessPaymentRequest;
import com.smartrestaurant.order.client.soap.ProcessPaymentResponse;
import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.smartrestaurant.order.exception.PaymentFaultException;
import com.smartrestaurant.order.model.PaymentMethod;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.ws.client.WebServiceClientException;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.client.SoapFaultClientException;

import java.math.BigDecimal;

/**
 * SOAP client of the Payment Service (inter-service call no. 2: gRPC service -> SOAP service).
 * Resilience: timeouts (see PaymentClientConfig), retry with exponential backoff (outermost),
 * circuit breaker (inside), and a fallback method used when every attempt failed or the circuit is open.
 */
@Component
public class PaymentClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentClient.class);

    private final WebServiceTemplate template;

    public PaymentClient(WebServiceTemplate paymentWebServiceTemplate) {
        this.template = paymentWebServiceTemplate;
    }

    @Retry(name = "payment", fallbackMethod = "paymentFallback")
    @CircuitBreaker(name = "payment")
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

    /** Fallback: a business fault is rethrown, any technical failure becomes a "deferred" payment. */
    public PaymentResult paymentFallback(Long orderId, String customerId, BigDecimal amount,
                                         String currency, PaymentMethod method, Throwable cause) {
        if (cause instanceof PaymentFaultException fault) {
            throw fault;
        }
        log.warn("Payment fallback for order {}: {}", orderId, cause.toString());
        return PaymentResult.deferred("Payment service unavailable");
    }
}
