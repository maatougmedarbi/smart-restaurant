package com.smartrestaurant.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory publish/subscribe of order status changes: feeds the WatchOrder gRPC stream.
 * Limit: subscribers live in this instance only (with several replicas a broker such as Kafka would be needed).
 */
@Component
public class OrderEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderEventPublisher.class);

    private final Map<Long, List<OrderStatusListener>> listeners = new ConcurrentHashMap<>();

    /** @return a Runnable that removes the subscription. */
    public Runnable subscribe(long orderId, OrderStatusListener listener) {
        listeners.computeIfAbsent(orderId, id -> new CopyOnWriteArrayList<>()).add(listener);
        return () -> listeners.computeIfPresent(orderId, (id, list) -> {
            list.remove(listener);
            return list.isEmpty() ? null : list;
        });
    }

    public void publish(OrderStatusEvent event) {
        List<OrderStatusListener> list = listeners.get(event.orderId());
        if (list == null) {
            return;
        }
        for (OrderStatusListener listener : list) {
            try {
                listener.onStatus(event);
            } catch (RuntimeException e) {
                log.warn("Status listener failed for order {}", event.orderId(), e);
            }
        }
    }
}
