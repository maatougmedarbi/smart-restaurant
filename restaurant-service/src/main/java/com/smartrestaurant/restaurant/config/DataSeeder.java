package com.smartrestaurant.restaurant.config;

import com.smartrestaurant.restaurant.model.Dish;
import com.smartrestaurant.restaurant.model.DishCategory;
import com.smartrestaurant.restaurant.model.Restaurant;
import com.smartrestaurant.restaurant.repository.DishRepository;
import com.smartrestaurant.restaurant.repository.RestaurantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Inserts the shared test data at startup, only when the tables are empty.
 * Dish IDs must be exactly 1 to 12 in this order: the Order Service and the demo rely on them.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final RestaurantRepository restaurantRepository;
    private final DishRepository dishRepository;

    public DataSeeder(RestaurantRepository restaurantRepository, DishRepository dishRepository) {
        this.restaurantRepository = restaurantRepository;
        this.dishRepository = dishRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (restaurantRepository.count() > 0 || dishRepository.count() > 0) {
            log.info("Seed skipped: database already contains data");
            return;
        }

        Restaurant napoli = restaurantRepository.save(
                new Restaurant("Pizza Napoli", "Rue de la Corniche, Monastir", "Italian", "+21673000000", true));
        Restaurant sushi = restaurantRepository.save(
                new Restaurant("Sushi House", "Avenue Habib Bourguiba, Sousse", "Japanese", "+21673000001", true));
        Restaurant grill = restaurantRepository.save(
                new Restaurant("Tunis Grill", "Avenue de la Liberte, Tunis", "Tunisian", "+21671000000", true));

        // Inserted one by one, in this exact order -> IDs 1 to 12
        List<Dish> dishes = List.of(
                dish(napoli, "Margherita", "Tomato, mozzarella, basil", "12.50", true, DishCategory.MAIN),         // 1
                dish(napoli, "Pepperoni", "Tomato, mozzarella, pepperoni", "15.00", true, DishCategory.MAIN),      // 2
                dish(napoli, "Tiramisu", "Coffee, mascarpone, cocoa", "6.00", true, DishCategory.DESSERT),         // 3
                dish(napoli, "Cola", "33 cl can", "3.00", false, DishCategory.DRINK),                              // 4 (unavailable)
                dish(sushi, "Miso Soup", "Tofu, wakame, spring onion", "5.50", true, DishCategory.STARTER),        // 5
                dish(sushi, "California Roll", "Crab, avocado, cucumber", "18.00", true, DishCategory.MAIN),       // 6
                dish(sushi, "Mochi", "Rice cake with ice cream", "7.00", true, DishCategory.DESSERT),              // 7
                dish(sushi, "Green Tea", "Hot jasmine green tea", "4.00", true, DishCategory.DRINK),               // 8
                dish(grill, "Brik", "Crispy pastry with egg and tuna", "4.50", true, DishCategory.STARTER),        // 9
                dish(grill, "Mixed Grill", "Lamb, merguez and chicken", "25.00", true, DishCategory.MAIN),         // 10
                dish(grill, "Makroudh", "Semolina pastry with dates", "3.50", true, DishCategory.DESSERT),         // 11
                dish(grill, "Citronnade", "Fresh lemonade", "3.00", true, DishCategory.DRINK));                    // 12
        dishRepository.saveAll(dishes);

        log.info("Seed data inserted: 3 restaurants, 12 dishes");
    }

    private static Dish dish(Restaurant restaurant, String name, String description, String price,
                             boolean available, DishCategory category) {
        return new Dish(restaurant, name, description, new BigDecimal(price), available, category);
    }
}
