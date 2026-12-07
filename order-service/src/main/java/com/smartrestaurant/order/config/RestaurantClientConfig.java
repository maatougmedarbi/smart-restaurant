package com.smartrestaurant.order.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the HTTP client used to call the Restaurant Service, with explicit timeouts. */
@Configuration
public class RestaurantClientConfig {

    @Bean
    public RestClient restaurantRestClient(
            @Value("${restaurant.service.url}") String baseUrl,
            @Value("${restaurant.service.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${restaurant.service.read-timeout-ms}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
