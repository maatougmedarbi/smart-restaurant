package com.smartrestaurant.restaurant.service;

import com.smartrestaurant.restaurant.dto.RestaurantRequest;
import com.smartrestaurant.restaurant.dto.RestaurantResponse;
import com.smartrestaurant.restaurant.exception.ResourceNotFoundException;
import com.smartrestaurant.restaurant.model.Restaurant;
import com.smartrestaurant.restaurant.repository.RestaurantRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests: the repository is replaced by a Mockito mock, no Spring context and no database.
 */
@ExtendWith(MockitoExtension.class)
class RestaurantServiceTest {

    @Mock
    private RestaurantRepository restaurantRepository;

    @InjectMocks
    private RestaurantService restaurantService;

    @Test
    void findById_whenRestaurantDoesNotExist_throwsNotFound() {
        when(restaurantRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Restaurant with id 99 not found");
    }

    @Test
    void create_withoutActiveFlag_defaultsToActive() {
        when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(invocation -> {
            Restaurant toSave = invocation.getArgument(0);
            toSave.setId(10L);
            return toSave;
        });

        RestaurantResponse response = restaurantService.create(
                new RestaurantRequest("Le Golfe", "Port El Kantaoui, Sousse", "Seafood", null, null));

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.name()).isEqualTo("Le Golfe");
        assertThat(response.active()).isTrue();
    }

    @Test
    void findAll_withCuisineType_usesTheFilteredQuery() {
        Restaurant napoli = new Restaurant("Pizza Napoli", "Rue de la Corniche, Monastir", "Italian", "+21673000000", true);
        napoli.setId(1L);
        when(restaurantRepository.findByCuisineTypeIgnoreCaseOrderByIdAsc("italian")).thenReturn(List.of(napoli));

        List<RestaurantResponse> result = restaurantService.findAll("italian");

        assertThat(result).extracting(RestaurantResponse::name).containsExactly("Pizza Napoli");
        verify(restaurantRepository, never()).findAllByOrderByIdAsc();
    }

    @Test
    void delete_whenRestaurantDoesNotExist_throwsNotFoundAndDeletesNothing() {
        when(restaurantRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.delete(99L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(restaurantRepository, never()).delete(any(Restaurant.class));
    }
}
