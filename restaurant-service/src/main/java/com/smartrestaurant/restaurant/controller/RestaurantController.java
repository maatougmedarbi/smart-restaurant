package com.smartrestaurant.restaurant.controller;

import com.smartrestaurant.restaurant.dto.RestaurantRequest;
import com.smartrestaurant.restaurant.dto.RestaurantResponse;
import com.smartrestaurant.restaurant.service.RestaurantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
 * REST resource "restaurants", versioned under /api/v1. URIs are nouns; the HTTP verb is the action.
 */
@RestController
@RequestMapping("/api/v1/restaurants")
@Tag(name = "Restaurants", description = "Create, read, update and delete restaurants")
public class RestaurantController {

    private final RestaurantService restaurantService;

    public RestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    @Operation(summary = "List restaurants, optionally filtered by cuisine type")
    public List<RestaurantResponse> getAll(
            @RequestParam(name = "cuisineType", required = false) String cuisineType) {
        return restaurantService.findAll(cuisineType);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one restaurant (404 if it does not exist)")
    public RestaurantResponse getById(@PathVariable("id") Long id) {
        return restaurantService.findById(id);
    }

    @PostMapping
    @Operation(summary = "Create a restaurant (201 + Location header)")
    public ResponseEntity<RestaurantResponse> create(@Valid @RequestBody RestaurantRequest request) {
        RestaurantResponse created = restaurantService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a restaurant (full update)")
    public RestaurantResponse update(@PathVariable("id") Long id,
                                     @Valid @RequestBody RestaurantRequest request) {
        return restaurantService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a restaurant and its dishes (204 No Content)")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        restaurantService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
