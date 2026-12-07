package com.smartrestaurant.restaurant.model;

/**
 * Allowed dish categories. Any other value in a request is rejected with 400.
 */
public enum DishCategory {
    STARTER,
    MAIN,
    DESSERT,
    DRINK
}
