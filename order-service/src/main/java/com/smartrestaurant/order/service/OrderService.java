package com.smartrestaurant.order.service;

import com.smartrestaurant.order.client.DishDto;
import com.smartrestaurant.order.client.RestaurantClient;
import com.smartrestaurant.order.exception.DishNotFoundException;
import com.smartrestaurant.order.exception.DishUnavailableException;
import com.smartrestaurant.order.exception.InvalidOrderException;
import com.smartrestaurant.order.exception.InvalidStatusTransitionException;
import com.smartrestaurant.order.exception.OrderNotFoundException;
import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderLine;
import com.smartrestaurant.order.model.OrderStatus;
import com.smartrestaurant.order.model.PaymentMethod;
import com.smartrestaurant.order.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Business logic of the Order Service. It knows nothing about gRPC. */
@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final RestaurantClient restaurantClient;

    public OrderService(OrderRepository orderRepository, RestaurantClient restaurantClient) {
        this.orderRepository = orderRepository;
        this.restaurantClient = restaurantClient;
    }

    /**
     * Validates the request, checks every dish with the Restaurant Service (REST),
     * computes the total and stores the order as PENDING.
     * Not @Transactional on purpose: no DB connection is held during network calls.
     */
    public CustomerOrder createOrder(String customerId, long restaurantId, List<OrderItemCommand> items,
                                     PaymentMethod paymentMethod, String deliveryAddress) {
        if (customerId == null || customerId.isBlank()) {
            throw new InvalidOrderException("customer_id is required");
        }
        if (restaurantId <= 0) {
            throw new InvalidOrderException("restaurant_id is required");
        }
        if (deliveryAddress == null || deliveryAddress.isBlank()) {
            throw new InvalidOrderException("delivery_address is required");
        }
        if (items == null || items.isEmpty()) {
            throw new InvalidOrderException("an order needs at least one item");
        }

        CustomerOrder order = new CustomerOrder(customerId, restaurantId, deliveryAddress, paymentMethod);
        BigDecimal total = BigDecimal.ZERO;

        for (OrderItemCommand item : items) {
            if (item.quantity() <= 0) {
                throw new InvalidOrderException("quantity must be greater than 0 (dish " + item.dishId() + ")");
            }
            DishDto dish = restaurantClient.findDish(item.dishId())
                    .orElseThrow(() -> new DishNotFoundException("Dish " + item.dishId() + " not found"));
            if (dish.restaurantId() == null || dish.restaurantId() != restaurantId) {
                throw new InvalidOrderException(
                        "Dish " + item.dishId() + " does not belong to restaurant " + restaurantId);
            }
            if (!dish.available()) {
                throw new DishUnavailableException("Dish " + item.dishId() + " is not available");
            }
            order.addLine(new OrderLine(dish.id(), dish.name(), item.quantity(), dish.price()));
            total = total.add(dish.price().multiply(BigDecimal.valueOf(item.quantity())));
        }
        order.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));

        // Payment (SOAP call) is added in the next step.
        return orderRepository.save(order);
    }

    @Transactional(readOnly = true)
    public CustomerOrder getOrder(long orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order " + orderId + " not found"));
    }

    @Transactional
    public CustomerOrder updateStatus(long orderId, OrderStatus newStatus) {
        CustomerOrder order = getOrder(orderId);
        if (!order.getStatus().canTransitionTo(newStatus)) {
            throw new InvalidStatusTransitionException(
                    "Cannot change order " + orderId + " from " + order.getStatus() + " to " + newStatus);
        }
        order.changeStatus(newStatus, "Status changed to " + newStatus);
        return orderRepository.save(order);
    }
}
