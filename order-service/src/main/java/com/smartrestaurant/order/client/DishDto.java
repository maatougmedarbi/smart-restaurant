package com.smartrestaurant.order.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/** Dish as returned by GET /api/v1/dishes/{id} of the Restaurant Service. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DishDto(Long id, Long restaurantId, String name, String description,
                      BigDecimal price, boolean available, String category) {
}
