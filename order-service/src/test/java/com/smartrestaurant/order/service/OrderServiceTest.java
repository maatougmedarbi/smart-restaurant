package com.smartrestaurant.order.service;

import com.smartrestaurant.order.client.DishDto;
import com.smartrestaurant.order.client.RestaurantClient;
import com.smartrestaurant.order.exception.DishNotFoundException;
import com.smartrestaurant.order.exception.DishUnavailableException;
import com.smartrestaurant.order.exception.InvalidOrderException;
import com.smartrestaurant.order.exception.InvalidStatusTransitionException;
import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderStatus;
import com.smartrestaurant.order.model.PaymentMethod;
import com.smartrestaurant.order.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Unit tests of the business logic: no Spring, no database, the REST client is mocked. */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private RestaurantClient restaurantClient;
    @InjectMocks
    private OrderService orderService;

    private DishDto dish(long id, long restaurantId, String price, boolean available) {
        return new DishDto(id, restaurantId, "Dish " + id, "desc", new BigDecimal(price), available, "MAIN");
    }

    private CustomerOrder create(List<OrderItemCommand> items) {
        return orderService.createOrder("c1", 10L, items, PaymentMethod.CARD, "Monastir");
    }

    @Test
    void createOrder_computesTotalAndStartsPending() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        when(restaurantClient.findDish(2L)).thenReturn(Optional.of(dish(2, 10, "6.00", true)));
        lenient().when(orderRepository.save(any(CustomerOrder.class))).thenAnswer(i -> i.getArgument(0));

        CustomerOrder order = create(List.of(new OrderItemCommand(1, 2), new OrderItemCommand(2, 1)));

        assertEquals(new BigDecimal("31.00"), order.getTotalAmount());
        assertEquals(OrderStatus.PENDING, order.getStatus());
        assertEquals(2, order.getItems().size());
    }

    @Test
    void createOrder_unknownDish_throwsNotFound() {
        when(restaurantClient.findDish(99L)).thenReturn(Optional.empty());
        assertThrows(DishNotFoundException.class, () -> create(List.of(new OrderItemCommand(99, 1))));
    }

    @Test
    void createOrder_unavailableDish_throws() {
        when(restaurantClient.findDish(4L)).thenReturn(Optional.of(dish(4, 10, "3.00", false)));
        assertThrows(DishUnavailableException.class, () -> create(List.of(new OrderItemCommand(4, 1))));
    }

    @Test
    void createOrder_dishFromOtherRestaurant_throwsInvalid() {
        when(restaurantClient.findDish(5L)).thenReturn(Optional.of(dish(5, 20, "9.00", true)));
        assertThrows(InvalidOrderException.class, () -> create(List.of(new OrderItemCommand(5, 1))));
    }

    @Test
    void createOrder_emptyOrBadQuantity_throwsInvalid() {
        assertThrows(InvalidOrderException.class, () -> create(List.of()));
        assertThrows(InvalidOrderException.class, () -> create(List.of(new OrderItemCommand(1, 0))));
    }

    @Test
    void updateStatus_allowedTransition() {
        CustomerOrder order = new CustomerOrder("c1", 10L, "Monastir", PaymentMethod.CARD);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(CustomerOrder.class))).thenAnswer(i -> i.getArgument(0));

        CustomerOrder updated = orderService.updateStatus(1L, OrderStatus.CONFIRMED);

        assertEquals(OrderStatus.CONFIRMED, updated.getStatus());
    }

    @Test
    void updateStatus_forbiddenTransition_throws() {
        CustomerOrder order = new CustomerOrder("c1", 10L, "Monastir", PaymentMethod.CARD);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThrows(InvalidStatusTransitionException.class,
                () -> orderService.updateStatus(1L, OrderStatus.DELIVERED));
    }
}
