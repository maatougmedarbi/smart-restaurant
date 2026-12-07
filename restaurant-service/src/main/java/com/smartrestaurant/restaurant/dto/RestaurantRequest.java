package com.smartrestaurant.restaurant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/restaurants. Validated with @Valid in the controller.
 * "active" is optional and defaults to true.
 */
public record RestaurantRequest(
        @NotBlank
        @Size(min = 2, max = 100)
        String name,

        @NotBlank
        @Size(max = 255)
        String address,

        @Size(max = 100)
        String cuisineType,

        @Size(max = 30)
        String phone,

        Boolean active
) {
}
