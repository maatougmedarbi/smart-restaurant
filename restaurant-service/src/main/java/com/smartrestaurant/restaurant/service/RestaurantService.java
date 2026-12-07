package com.smartrestaurant.restaurant.service;

import com.smartrestaurant.restaurant.dto.RestaurantRequest;
import com.smartrestaurant.restaurant.dto.RestaurantResponse;
import com.smartrestaurant.restaurant.exception.ResourceNotFoundException;
import com.smartrestaurant.restaurant.model.Restaurant;
import com.smartrestaurant.restaurant.repository.RestaurantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Business logic for restaurants. Controllers only translate HTTP to calls on this class.
 */
@Service
public class RestaurantService {

    private static final Logger log = LoggerFactory.getLogger(RestaurantService.class);

    private final RestaurantRepository restaurantRepository;

    public RestaurantService(RestaurantRepository restaurantRepository) {
        this.restaurantRepository = restaurantRepository;
    }

    @Transactional(readOnly = true)
    public List<RestaurantResponse> findAll(String cuisineType) {
        List<Restaurant> restaurants = (cuisineType == null || cuisineType.isBlank())
                ? restaurantRepository.findAllByOrderByIdAsc()
                : restaurantRepository.findByCuisineTypeIgnoreCaseOrderByIdAsc(cuisineType);
        return restaurants.stream().map(RestaurantResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public RestaurantResponse findById(Long id) {
        return RestaurantResponse.from(getRestaurant(id));
    }

    @Transactional
    public RestaurantResponse create(RestaurantRequest request) {
        Restaurant restaurant = new Restaurant();
        apply(request, restaurant);
        Restaurant saved = restaurantRepository.save(restaurant);
        log.info("Created restaurant id={} name={}", saved.getId(), saved.getName());
        return RestaurantResponse.from(saved);
    }

    /** Full update (PUT): every field is replaced by the request values. */
    @Transactional
    public RestaurantResponse update(Long id, RestaurantRequest request) {
        Restaurant restaurant = getRestaurant(id);
        apply(request, restaurant);
        return RestaurantResponse.from(restaurantRepository.save(restaurant));
    }

    /** Deleting a restaurant also deletes its dishes (cascade on the one-to-many relation). */
    @Transactional
    public void delete(Long id) {
        Restaurant restaurant = getRestaurant(id);
        restaurantRepository.delete(restaurant);
        log.info("Deleted restaurant id={} and its dishes", id);
    }

    private Restaurant getRestaurant(Long id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant", id));
    }

    private static void apply(RestaurantRequest request, Restaurant restaurant) {
        restaurant.setName(request.name());
        restaurant.setAddress(request.address());
        restaurant.setCuisineType(request.cuisineType());
        restaurant.setPhone(request.phone());
        restaurant.setActive(request.active() == null || request.active());
    }
}
