package com.smartrestaurant.order.client;

import com.smartrestaurant.order.model.PaymentMethod;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.core.WebServiceTemplate;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Demonstrates retry, circuit breaker and fallback with a simulated Payment Service outage. */
@SpringBootTest(properties = "grpc.server.port=0")
@ActiveProfiles("local")
class PaymentClientResilienceTest {

    @MockBean
    private WebServiceTemplate paymentWebServiceTemplate;
    @Autowired
    private PaymentClient paymentClient;
    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void setUp() {
        circuitBreakerRegistry.circuitBreaker("payment").reset();
        when(paymentWebServiceTemplate.marshalSendAndReceive(any(Object.class)))
                .thenThrow(new WebServiceIOException("simulated outage"));
    }

    private PaymentResult pay() {
        return paymentClient.process(1L, "customer-1", new BigDecimal("10.00"), "TND", PaymentMethod.CARD);
    }

    @Test
    void outage_isRetriedThreeTimes_thenFallbackDefersPayment() {
        PaymentResult result = pay();

        verify(paymentWebServiceTemplate, times(3)).marshalSendAndReceive(any(Object.class));
        assertTrue(result.deferred());
    }

    @Test
    void repeatedOutage_opensCircuit_andCallsAreShortCircuited() {
        pay();
        pay();
        assertEquals(CircuitBreaker.State.OPEN, circuitBreakerRegistry.circuitBreaker("payment").getState());

        clearInvocations(paymentWebServiceTemplate);
        PaymentResult result = pay();

        verify(paymentWebServiceTemplate, never()).marshalSendAndReceive(any(Object.class)); // no network call
        assertTrue(result.deferred());
    }
}
