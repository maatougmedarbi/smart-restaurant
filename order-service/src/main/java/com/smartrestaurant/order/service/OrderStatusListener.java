package com.smartrestaurant.order.service;

@FunctionalInterface
public interface OrderStatusListener {
    void onStatus(OrderStatusEvent event);
}
