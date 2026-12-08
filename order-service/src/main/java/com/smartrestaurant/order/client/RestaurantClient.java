package com.smartrestaurant.order.client;

import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Optional;

/**
 * REST client of the Restaurant Service (inter-service call no. 1: gRPC service -> REST service).
 * Resilience: timeouts (see RestaurantClientConfig), retry (outermost) and circuit breaker (inside).
 * Retrying is safe because GET is idempotent. Only technical failures are retried and counted by the circuit
 * breaker; a 404 is a normal answer. There is no fallback: without the dish the order cannot be validated,
 * so the client gets UNAVAILABLE (an open circuit is mapped to UNAVAILABLE by GrpcExceptionAdvice).
 */
@Component
public class RestaurantClient {

    private final RestClient restClient;

    public RestaurantClient(RestClient restaurantRestClient) {
        this.restClient = restaurantRestClient;
    }

    /** @return the dish, or empty if the Restaurant Service answers 404. */
    @Retry(name = "restaurant")
    @CircuitBreaker(name = "restaurant")
    public Optional<DishDto> findDish(long dishId) {
        try {
            DishDto dish = restClient.get()
                    .uri("/api/v1/dishes/{id}", dishId)
                    .retrieve()
                    .body(DishDto.class);
            return Optional.ofNullable(dish);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (HttpStatusCodeException | ResourceAccessException e) {
            // 5xx, connection refused, timeout...
            throw new DownstreamUnavailableException("restaurant-service", e);
        }
    }
}
