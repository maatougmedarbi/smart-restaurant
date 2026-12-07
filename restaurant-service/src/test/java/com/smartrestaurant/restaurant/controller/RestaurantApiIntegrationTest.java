package com.smartrestaurant.restaurant.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test: the whole application starts (controllers, validation, error handler, JPA)
 * on the in-memory H2 database of the 'test' profile, with the seed data loaded.
 * MockMvc sends real HTTP-like requests without opening a network port.
 * Tests that modify data create their own records, so the seed data stays untouched.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RestaurantApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void getSeededDish_returnsTheContractShapeReadByTheOrderService() throws Exception {
        mockMvc.perform(get("/api/v1/dishes/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.restaurantId").value(1))
                .andExpect(jsonPath("$.name").value("Margherita"))
                .andExpect(jsonPath("$.price").value(12.5))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.category").value("MAIN"));
    }

    @Test
    void seededCola_isUnavailable() throws Exception {
        mockMvc.perform(get("/api/v1/dishes/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cola"))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void createRestaurant_returns201WithLocationHeader() throws Exception {
        String body = """
                {"name": "Le Golfe", "address": "Port El Kantaoui, Sousse",
                 "cuisineType": "Seafood", "phone": "+21673000099"}
                """;

        mockMvc.perform(post("/api/v1/restaurants").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/restaurants/")))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Le Golfe"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void unknownDish_returns404WithTheErrorJsonShape() throws Exception {
        mockMvc.perform(get("/api/v1/dishes/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Dish with id 99999 not found"))
                .andExpect(jsonPath("$.path").value("/api/v1/dishes/99999"))
                .andExpect(jsonPath("$.fieldErrors").isArray());
    }

    @Test
    void createDishWithPriceZero_returns400WithFieldErrors() throws Exception {
        String body = """
                {"name": "Free Pizza", "price": 0, "category": "MAIN"}
                """;

        mockMvc.perform(post("/api/v1/restaurants/1/dishes").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("price"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be greater than or equal to 0.01"));
    }

    @Test
    void createDishWithUnknownCategory_returns400OnCategory() throws Exception {
        String body = """
                {"name": "Couscous", "price": 12.00, "category": "PASTA"}
                """;

        mockMvc.perform(post("/api/v1/restaurants/1/dishes").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("category"));
    }

    @Test
    void createDishThenPatchAvailability_returnsTheUpdatedDish() throws Exception {
        String body = """
                {"name": "Calzone", "description": "Folded pizza", "price": 14.00, "category": "MAIN"}
                """;

        MvcResult created = mockMvc.perform(post("/api/v1/restaurants/1/dishes")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/dishes/")))
                .andExpect(jsonPath("$.restaurantId").value(1))
                .andExpect(jsonPath("$.available").value(true))
                .andReturn();
        String dishPath = pathOf(created.getResponse().getHeader("Location"));

        mockMvc.perform(patch(dishPath + "/availability")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"available\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Calzone"))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void patchAvailabilityWithoutValue_returns400() throws Exception {
        mockMvc.perform(patch("/api/v1/dishes/1/availability")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("available"));
    }

    @Test
    void filterAvailableDishes_excludesTheUnavailableCola() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants/1/dishes").param("available", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", not(hasItem("Cola"))))
                .andExpect(jsonPath("$[*].available", everyItem(is(true))));
    }

    @Test
    void dishesOfUnknownRestaurant_returns404() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants/99999/dishes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Restaurant with id 99999 not found"));
    }

    @Test
    void deleteRestaurant_returns204ThenTheRestaurantIsGone() throws Exception {
        String body = """
                {"name": "Temporary Place", "address": "Somewhere, Monastir"}
                """;
        MvcResult created = mockMvc.perform(post("/api/v1/restaurants")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        String restaurantPath = pathOf(created.getResponse().getHeader("Location"));

        mockMvc.perform(delete(restaurantPath)).andExpect(status().isNoContent());
        mockMvc.perform(get(restaurantPath)).andExpect(status().isNotFound());
    }

    @Test
    void unknownUrl_returns404InTheSameErrorFormat() throws Exception {
        mockMvc.perform(get("/api/v1/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value("/api/v1/unknown"));
    }

    /** "http://localhost/api/v1/dishes/13" -> "/api/v1/dishes/13" */
    private static String pathOf(String location) {
        return location.substring(location.indexOf("/api/v1/"));
    }
}
