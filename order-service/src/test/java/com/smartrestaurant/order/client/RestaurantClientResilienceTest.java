package com.smartrestaurant.order.client;

import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Retry and circuit breaker of the REST call to the Restaurant Service. A tiny HTTP server from the JDK plays
 * the Restaurant Service, so the real RestClient, timeouts and Resilience4j aspects are used.
 */
@SpringBootTest(properties = "grpc.server.port=0")
@ActiveProfiles("local")
class RestaurantClientResilienceTest {

    private static final AtomicInteger hits = new AtomicInteger();
    private static volatile int answerStatus = 503;
    private static final HttpServer fakeRestaurantService = startFakeRestaurantService();

    @Autowired
    private RestaurantClient restaurantClient;
    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    private static HttpServer startFakeRestaurantService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/dishes/", exchange -> {
                hits.incrementAndGet();
                exchange.sendResponseHeaders(answerStatus, -1); // no body
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void restaurantUrl(DynamicPropertyRegistry registry) {
        registry.add("restaurant.service.url",
                () -> "http://127.0.0.1:" + fakeRestaurantService.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        fakeRestaurantService.stop(0);
    }

    @BeforeEach
    void setUp() {
        circuitBreakerRegistry.circuitBreaker("restaurant").reset();
        hits.set(0);
        answerStatus = 503;
    }

    @Test
    void serverError_isRetriedThreeTimes_thenUnavailable() {
        assertThrows(DownstreamUnavailableException.class, () -> restaurantClient.findDish(1L));
        assertEquals(3, hits.get());
    }

    @Test
    void repeatedFailures_openCircuit_andCallsAreShortCircuited() {
        assertThrows(DownstreamUnavailableException.class, () -> restaurantClient.findDish(1L)); // 3 failures
        // the 4th failure gives 100 % failures over the last 4 calls: the circuit opens in the middle of this call,
        // so its next retry attempt is refused without any network call
        assertThrows(CallNotPermittedException.class, () -> restaurantClient.findDish(1L));
        assertEquals(4, hits.get());
        assertEquals(CircuitBreaker.State.OPEN, circuitBreakerRegistry.circuitBreaker("restaurant").getState());

        hits.set(0);
        assertThrows(CallNotPermittedException.class, () -> restaurantClient.findDish(1L));
        assertEquals(0, hits.get()); // no network call while the circuit is open
    }

    @Test
    void notFound_isANormalAnswer_notRetried_notCountedAsFailure() {
        answerStatus = 404;

        assertTrue(restaurantClient.findDish(99L).isEmpty());

        assertEquals(1, hits.get());
        assertEquals(0, circuitBreakerRegistry.circuitBreaker("restaurant").getMetrics().getNumberOfFailedCalls());
    }
}
