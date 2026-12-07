package com.smartrestaurant.order.client;

import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Optional;

/** REST client of the Restaurant Service (inter-service call no. 1: gRPC service -> REST service). */
@Component
public class RestaurantClient {

    private final RestClient restClient;

    public RestaurantClient(RestClient restaurantRestClient) {
        this.restClient = restaurantRestClient;
    }

    /** @return the dish, or empty if the Restaurant Service answers 404. */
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
