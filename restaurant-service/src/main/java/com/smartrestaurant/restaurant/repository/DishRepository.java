package com.smartrestaurant.restaurant.repository;

import com.smartrestaurant.restaurant.model.Dish;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Data access for dishes. "RestaurantId" in a method name means the path restaurant.id.
 */
public interface DishRepository extends JpaRepository<Dish, Long> {

    List<Dish> findByRestaurantIdOrderByIdAsc(Long restaurantId);

    List<Dish> findByRestaurantIdAndAvailableOrderByIdAsc(Long restaurantId, boolean available);
}
