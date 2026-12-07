package com.smartrestaurant.restaurant.repository;

import com.smartrestaurant.restaurant.model.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data generates the implementation at runtime (save, findById, findAll, delete...).
 * Extra queries are derived from the method name.
 */
public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    List<Restaurant> findAllByOrderByIdAsc();

    List<Restaurant> findByCuisineTypeIgnoreCaseOrderByIdAsc(String cuisineType);
}
