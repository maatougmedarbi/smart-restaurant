package com.smartrestaurant.restaurant.service;

import com.smartrestaurant.restaurant.dto.DishRequest;
import com.smartrestaurant.restaurant.dto.DishResponse;
import com.smartrestaurant.restaurant.exception.ResourceNotFoundException;
import com.smartrestaurant.restaurant.model.Dish;
import com.smartrestaurant.restaurant.model.Restaurant;
import com.smartrestaurant.restaurant.repository.DishRepository;
import com.smartrestaurant.restaurant.repository.RestaurantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Business logic for dishes. Rule: a dish always belongs to an existing restaurant.
 */
@Service
public class DishService {

    private static final Logger log = LoggerFactory.getLogger(DishService.class);

    private final DishRepository dishRepository;
    private final RestaurantRepository restaurantRepository;

    public DishService(DishRepository dishRepository, RestaurantRepository restaurantRepository) {
        this.dishRepository = dishRepository;
        this.restaurantRepository = restaurantRepository;
    }

    /** Dishes of one restaurant; "available" is an optional filter (null = all dishes). */
    @Transactional(readOnly = true)
    public List<DishResponse> findByRestaurant(Long restaurantId, Boolean available) {
        if (!restaurantRepository.existsById(restaurantId)) {
            throw new ResourceNotFoundException("Restaurant", restaurantId);
        }
        List<Dish> dishes = (available == null)
                ? dishRepository.findByRestaurantIdOrderByIdAsc(restaurantId)
                : dishRepository.findByRestaurantIdAndAvailableOrderByIdAsc(restaurantId, available);
        return dishes.stream().map(DishResponse::from).toList();
    }

    /** Called by the Order Service (GET /api/v1/dishes/{id}) to check existence, availability and price. */
    @Transactional(readOnly = true)
    public DishResponse findById(Long id) {
        return DishResponse.from(getDish(id));
    }

    @Transactional
    public DishResponse create(Long restaurantId, DishRequest request) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant", restaurantId));
        Dish dish = new Dish();
        dish.setRestaurant(restaurant);
        apply(request, dish);
        Dish saved = dishRepository.save(dish);
        log.info("Created dish id={} in restaurant id={}", saved.getId(), restaurantId);
        return DishResponse.from(saved);
    }

    /** Full update (PUT). The dish stays in the same restaurant. */
    @Transactional
    public DishResponse update(Long id, DishRequest request) {
        Dish dish = getDish(id);
        apply(request, dish);
        return DishResponse.from(dishRepository.save(dish));
    }

    /** Partial update (PATCH): only the availability flag changes. */
    @Transactional
    public DishResponse updateAvailability(Long id, boolean available) {
        Dish dish = getDish(id);
        dish.setAvailable(available);
        log.info("Dish id={} availability set to {}", id, available);
        return DishResponse.from(dishRepository.save(dish));
    }

    @Transactional
    public void delete(Long id) {
        Dish dish = getDish(id);
        dishRepository.delete(dish);
        log.info("Deleted dish id={}", id);
    }

    private Dish getDish(Long id) {
        return dishRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Dish", id));
    }

    private static void apply(DishRequest request, Dish dish) {
        dish.setName(request.name());
        dish.setDescription(request.description());
        dish.setPrice(request.price());
        dish.setAvailable(request.available() == null || request.available());
        dish.setCategory(request.category());
    }
}
