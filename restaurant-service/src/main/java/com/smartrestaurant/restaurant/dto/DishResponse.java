package com.smartrestaurant.restaurant.dto;

import com.smartrestaurant.restaurant.model.Dish;
import com.smartrestaurant.restaurant.model.DishCategory;

import java.math.BigDecimal;

/**
 * Dish JSON returned by the API. This exact shape is read by the Order Service:
 * { "id", "restaurantId", "name", "description", "price", "available", "category" }
 */
public record DishResponse(
        Long id,
        Long restaurantId,
        String name,
        String description,
        BigDecimal price,
        boolean available,
        DishCategory category
) {

    public static DishResponse from(Dish dish) {
        return new DishResponse(
                dish.getId(),
                dish.getRestaurant().getId(),
                dish.getName(),
                dish.getDescription(),
                dish.getPrice(),
                dish.isAvailable(),
                dish.getCategory());
    }
}
