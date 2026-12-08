package com.smartrestaurant.order.service;

import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderStatus;

import java.time.Instant;

/** A status change of an order. */
public record OrderStatusEvent(Long orderId, OrderStatus status, String message, Instant at) {

    public static OrderStatusEvent of(CustomerOrder order) {
        return new OrderStatusEvent(order.getId(), order.getStatus(), order.getStatusMessage(), Instant.now());
    }
}
