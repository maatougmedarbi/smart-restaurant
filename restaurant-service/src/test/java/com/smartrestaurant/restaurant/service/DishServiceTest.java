package com.smartrestaurant.restaurant.service;

import com.smartrestaurant.restaurant.dto.DishRequest;
import com.smartrestaurant.restaurant.dto.DishResponse;
import com.smartrestaurant.restaurant.exception.ResourceNotFoundException;
import com.smartrestaurant.restaurant.model.Dish;
import com.smartrestaurant.restaurant.model.DishCategory;
import com.smartrestaurant.restaurant.model.Restaurant;
import com.smartrestaurant.restaurant.repository.DishRepository;
import com.smartrestaurant.restaurant.repository.RestaurantRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the dish rules: a dish needs an existing restaurant, availability toggle, filters.
 */
@ExtendWith(MockitoExtension.class)
class DishServiceTest {

    @Mock
    private DishRepository dishRepository;

    @Mock
    private RestaurantRepository restaurantRepository;

    @InjectMocks
    private DishService dishService;

    private static Restaurant pizzaNapoli() {
        Restaurant restaurant = new Restaurant("Pizza Napoli", "Rue de la Corniche, Monastir", "Italian", "+21673000000", true);
        restaurant.setId(1L);
        return restaurant;
    }

    @Test
    void create_whenRestaurantDoesNotExist_throwsNotFoundAndSavesNothing() {
        when(restaurantRepository.findById(99L)).thenReturn(Optional.empty());
        DishRequest request = new DishRequest("Calzone", null, new BigDecimal("14.00"), null, DishCategory.MAIN);

        assertThatThrownBy(() -> dishService.create(99L, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Restaurant with id 99 not found");
        verify(dishRepository, never()).save(any(Dish.class));
    }

    @Test
    void create_attachesDishToRestaurantAndDefaultsToAvailable() {
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(pizzaNapoli()));
        when(dishRepository.save(any(Dish.class))).thenAnswer(invocation -> {
            Dish toSave = invocation.getArgument(0);
            toSave.setId(13L);
            return toSave;
        });

        DishResponse response = dishService.create(1L,
                new DishRequest("Calzone", "Folded pizza", new BigDecimal("14.00"), null, DishCategory.MAIN));

        assertThat(response.id()).isEqualTo(13L);
        assertThat(response.restaurantId()).isEqualTo(1L);
        assertThat(response.available()).isTrue();
        assertThat(response.price()).isEqualByComparingTo(new BigDecimal("14.00"));
    }

    @Test
    void updateAvailability_changesOnlyTheAvailableFlag() {
        Dish cola = new Dish(pizzaNapoli(), "Cola", "33 cl can", new BigDecimal("3.00"), false, DishCategory.DRINK);
        cola.setId(4L);
        when(dishRepository.findById(4L)).thenReturn(Optional.of(cola));
        when(dishRepository.save(cola)).thenReturn(cola);

        DishResponse response = dishService.updateAvailability(4L, true);

        assertThat(response.available()).isTrue();
        assertThat(response.name()).isEqualTo("Cola");
        assertThat(response.price()).isEqualByComparingTo(new BigDecimal("3.00"));
    }

    @Test
    void findById_whenDishDoesNotExist_throwsNotFound() {
        when(dishRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> dishService.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Dish with id 99 not found");
    }

    @Test
    void findByRestaurant_whenRestaurantDoesNotExist_throwsNotFound() {
        when(restaurantRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> dishService.findByRestaurant(99L, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void findByRestaurant_withAvailableFilter_usesTheFilteredQuery() {
        Dish margherita = new Dish(pizzaNapoli(), "Margherita", "Tomato, mozzarella, basil",
                new BigDecimal("12.50"), true, DishCategory.MAIN);
        margherita.setId(1L);
        when(restaurantRepository.existsById(1L)).thenReturn(true);
        when(dishRepository.findByRestaurantIdAndAvailableOrderByIdAsc(1L, true)).thenReturn(List.of(margherita));

        List<DishResponse> result = dishService.findByRestaurant(1L, true);

        assertThat(result).extracting(DishResponse::name).containsExactly("Margherita");
        verify(dishRepository, never()).findByRestaurantIdOrderByIdAsc(any());
    }
}
