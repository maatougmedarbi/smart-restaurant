package com.smartrestaurant.order.service;

/** One requested item (independent from gRPC classes). */
public record OrderItemCommand(long dishId, int quantity) {
}
