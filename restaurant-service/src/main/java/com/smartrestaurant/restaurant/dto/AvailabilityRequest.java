package com.smartrestaurant.restaurant.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Body of PATCH /api/v1/dishes/{id}/availability, for example {"available": false}.
 */
public record AvailabilityRequest(
        @NotNull
        Boolean available
) {
}
