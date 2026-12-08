package com.smartrestaurant.order.service;

import com.smartrestaurant.order.client.DishDto;
import com.smartrestaurant.order.client.PaymentClient;
import com.smartrestaurant.order.client.PaymentResult;
import com.smartrestaurant.order.client.RestaurantClient;
import com.smartrestaurant.order.exception.DishNotFoundException;
import com.smartrestaurant.order.exception.DishUnavailableException;
import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.smartrestaurant.order.exception.InvalidOrderException;
import com.smartrestaurant.order.exception.InvalidStatusTransitionException;
import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderStatus;
import com.smartrestaurant.order.model.PaymentMethod;
import com.smartrestaurant.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests of the business logic: no Spring, no database; REST and SOAP clients are mocked. */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private RestaurantClient restaurantClient;
    @Mock
    private PaymentClient paymentClient;
    @Mock
    private OrderEventPublisher eventPublisher;
    @InjectMocks
    private OrderService orderService;

    @BeforeEach
    void stubSave() {
        // behaves like the database: assigns an id
        lenient().when(orderRepository.save(any(CustomerOrder.class))).thenAnswer(i -> {
            CustomerOrder o = i.getArgument(0);
            ReflectionTestUtils.setField(o, "id", 1L);
            return o;
        });
    }

    private DishDto dish(long id, long restaurantId, String price, boolean available) {
        return new DishDto(id, restaurantId, "Dish " + id, "desc", new BigDecimal(price), available, "MAIN");
    }

    private void paymentReturns(PaymentResult result) {
        when(paymentClient.process(any(), any(), any(), any(), any())).thenReturn(result);
    }

    private CustomerOrder create(List<OrderItemCommand> items) {
        return orderService.createOrder("c1", 10L, items, PaymentMethod.CARD, "Monastir");
    }

    private CustomerOrder pendingOrder() {
        CustomerOrder order = new CustomerOrder("c1", 10L, "Monastir", PaymentMethod.CARD);
        ReflectionTestUtils.setField(order, "id", 1L);
        return order;
    }

    @Test
    void createOrder_approvedPayment_confirmsAndComputesTotal() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        when(restaurantClient.findDish(2L)).thenReturn(Optional.of(dish(2, 10, "6.00", true)));
        paymentReturns(new PaymentResult("TX-1", true, "Payment approved"));

        CustomerOrder order = create(List.of(new OrderItemCommand(1, 2), new OrderItemCommand(2, 1)));

        assertEquals(new BigDecimal("31.00"), order.getTotalAmount());
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals("TX-1", order.getTransactionId());
        assertEquals(2, order.getItems().size());
    }

    @Test
    void createOrder_rejectedPayment_paymentFailed() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        paymentReturns(new PaymentResult("TX-2", false, "limit exceeded"));

        CustomerOrder order = create(List.of(new OrderItemCommand(1, 1)));
        assertEquals(OrderStatus.PAYMENT_FAILED, order.getStatus());
        assertEquals("Payment rejected: limit exceeded", order.getStatusMessage());
    }

    @Test
    void createOrder_rejectedWithPrefixedMessage_prefixNotDuplicated() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        // message exactly as the Payment Service sends it
        paymentReturns(new PaymentResult("TX-3", false, "Payment rejected: customer is blocked"));

        assertEquals("Payment rejected: customer is blocked",
                create(List.of(new OrderItemCommand(1, 1))).getStatusMessage());
    }

    @Test
    void createOrder_paymentServiceDown_orderStaysPending() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        when(paymentClient.process(any(), any(), any(), any(), any()))
                .thenThrow(new DownstreamUnavailableException("payment-service", new RuntimeException("down")));

        assertEquals(OrderStatus.PENDING, create(List.of(new OrderItemCommand(1, 1))).getStatus());
    }

    @Test
    void createOrder_deferredPayment_orderStaysPending() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, 10, "12.50", true)));
        paymentReturns(PaymentResult.deferred("circuit open"));

        assertEquals(OrderStatus.PENDING, create(List.of(new OrderItemCommand(1, 1))).getStatus());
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
        when(orderRepository.findById(1L)).thenReturn(Optional.of(pendingOrder()));
        assertEquals(OrderStatus.CONFIRMED, orderService.updateStatus(1L, OrderStatus.CONFIRMED).getStatus());
    }

    @Test
    void updateStatus_forbiddenTransition_throws() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(pendingOrder()));
        assertThrows(InvalidStatusTransitionException.class,
                () -> orderService.updateStatus(1L, OrderStatus.DELIVERED));
    }

    // ---- automatic retry of the orders kept PENDING by the payment fallback ----

    private CustomerOrder pendingOrder(long id) {
        CustomerOrder order = new CustomerOrder("c1", 10L, "Monastir", PaymentMethod.CARD);
        ReflectionTestUtils.setField(order, "id", id);
        order.setTotalAmount(new BigDecimal("25.00"));
        return order;
    }

    private void pendingOrdersInDb(CustomerOrder... orders) {
        when(orderRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(OrderStatus.PENDING), any(Instant.class)))
                .thenReturn(List.of(orders));
        for (CustomerOrder order : orders) {
            // the order as it is currently stored: still PENDING
            lenient().when(orderRepository.findById(order.getId())).thenReturn(Optional.of(pendingOrder(order.getId())));
        }
    }

    @Test
    void retryPendingPayments_paymentBack_confirmsAndNotifiesWatchers() {
        CustomerOrder order = pendingOrder(7);
        pendingOrdersInDb(order);
        paymentReturns(new PaymentResult("TX-7", true, "Payment approved"));

        assertEquals(1, orderService.retryPendingPayments(Instant.now()));

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals("TX-7", order.getTransactionId());
        verify(orderRepository).save(order);
        verify(eventPublisher).publish(any(OrderStatusEvent.class)); // WatchOrder streams get CONFIRMED
    }

    @Test
    void retryPendingPayments_paymentStillDown_keepsPendingAndStopsTheRound() {
        CustomerOrder first = pendingOrder(7);
        CustomerOrder second = pendingOrder(8);
        pendingOrdersInDb(first, second);
        paymentReturns(PaymentResult.deferred("circuit open"));

        assertEquals(0, orderService.retryPendingPayments(Instant.now()));

        assertEquals(OrderStatus.PENDING, first.getStatus());
        verify(paymentClient, times(1)).process(any(), any(), any(), any(), any()); // order 8 waits for next round
        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publish(any());
    }

    @Test
    void retryPendingPayments_orderCancelledMeanwhile_isNotOverwritten() {
        CustomerOrder order = pendingOrder(7);
        when(orderRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(OrderStatus.PENDING), any(Instant.class)))
                .thenReturn(List.of(order));
        CustomerOrder cancelled = pendingOrder(7);
        cancelled.changeStatus(OrderStatus.CANCELLED, "Status changed to CANCELLED");
        when(orderRepository.findById(7L)).thenReturn(Optional.of(cancelled));
        paymentReturns(new PaymentResult("TX-7", true, "Payment approved"));

        assertEquals(0, orderService.retryPendingPayments(Instant.now()));

        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publish(any());
    }
}
