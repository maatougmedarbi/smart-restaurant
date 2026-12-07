package com.smartrestaurant.restaurant.dto;

import com.smartrestaurant.restaurant.model.DishCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Body of POST /api/v1/restaurants/{restaurantId}/dishes and PUT /api/v1/dishes/{id}.
 * "available" is optional and defaults to true. An unknown category is rejected with 400.
 */
public record DishRequest(
        @NotBlank
        @Size(max = 100)
        String name,

        @Size(max = 500)
        String description,

        @NotNull
        @DecimalMin("0.01")
        BigDecimal price,

        Boolean available,

        @NotNull
        DishCategory category
) {
}
