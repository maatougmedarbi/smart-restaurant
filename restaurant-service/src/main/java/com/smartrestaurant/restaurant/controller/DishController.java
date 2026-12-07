package com.smartrestaurant.restaurant.controller;

import com.smartrestaurant.restaurant.dto.AvailabilityRequest;
import com.smartrestaurant.restaurant.dto.DishRequest;
import com.smartrestaurant.restaurant.dto.DishResponse;
import com.smartrestaurant.restaurant.service.DishService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * REST resource "dishes". Dishes are listed and created under their restaurant
 * (/restaurants/{restaurantId}/dishes) and then addressed directly by id (/dishes/{id}).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Dishes", description = "Menus: dishes of a restaurant and their availability")
public class DishController {

    private final DishService dishService;

    public DishController(DishService dishService) {
        this.dishService = dishService;
    }

    @GetMapping("/restaurants/{restaurantId}/dishes")
    @Operation(summary = "List the dishes of a restaurant, optionally only available ones")
    public List<DishResponse> getByRestaurant(
            @PathVariable("restaurantId") Long restaurantId,
            @RequestParam(name = "available", required = false) Boolean available) {
        return dishService.findByRestaurant(restaurantId, available);
    }

    @PostMapping("/restaurants/{restaurantId}/dishes")
    @Operation(summary = "Add a dish to a restaurant (201 + Location /api/v1/dishes/{id})")
    public ResponseEntity<DishResponse> create(@PathVariable("restaurantId") Long restaurantId,
                                               @Valid @RequestBody DishRequest request) {
        DishResponse created = dishService.create(restaurantId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/dishes/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/dishes/{id}")
    @Operation(summary = "Get one dish. Called by the Order Service to check availability and price")
    public DishResponse getById(@PathVariable("id") Long id) {
        return dishService.findById(id);
    }

    @PutMapping("/dishes/{id}")
    @Operation(summary = "Replace a dish (full update)")
    public DishResponse update(@PathVariable("id") Long id, @Valid @RequestBody DishRequest request) {
        return dishService.update(id, request);
    }

    @DeleteMapping("/dishes/{id}")
    @Operation(summary = "Delete a dish (204 No Content)")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        dishService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/dishes/{id}/availability")
    @Operation(summary = "Change only the availability of a dish, body {\"available\": false}")
    public DishResponse updateAvailability(@PathVariable("id") Long id,
                                           @Valid @RequestBody AvailabilityRequest request) {
        return dishService.updateAvailability(id, request.available());
    }
}
