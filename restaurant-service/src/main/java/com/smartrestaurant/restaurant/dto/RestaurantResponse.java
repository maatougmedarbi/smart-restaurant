package com.smartrestaurant.restaurant.dto;

import com.smartrestaurant.restaurant.model.Restaurant;

/**
 * Restaurant JSON returned by the API. The JPA entity itself is never exposed.
 */
public record RestaurantResponse(
        Long id,
        String name,
        String address,
        String cuisineType,
        String phone,
        boolean active
) {

    public static RestaurantResponse from(Restaurant restaurant) {
        return new RestaurantResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getAddress(),
                restaurant.getCuisineType(),
                restaurant.getPhone(),
                restaurant.isActive());
    }
}
