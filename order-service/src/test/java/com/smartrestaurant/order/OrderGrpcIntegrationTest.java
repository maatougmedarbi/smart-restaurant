package com.smartrestaurant.order;

import com.smartrestaurant.order.client.DishDto;
import com.smartrestaurant.order.client.PaymentClient;
import com.smartrestaurant.order.client.PaymentResult;
import com.smartrestaurant.order.client.RestaurantClient;
import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.smartrestaurant.order.grpc.CreateOrderRequest;
import com.smartrestaurant.order.grpc.GetOrderRequest;
import com.smartrestaurant.order.grpc.OrderItemRequest;
import com.smartrestaurant.order.grpc.OrderResponse;
import com.smartrestaurant.order.grpc.OrderServiceGrpc;
import com.smartrestaurant.order.grpc.OrderStatus;
import com.smartrestaurant.order.grpc.OrderStatusUpdate;
import com.smartrestaurant.order.grpc.PaymentMethod;
import com.smartrestaurant.order.grpc.UpdateOrderStatusRequest;
import com.smartrestaurant.order.grpc.WatchOrderRequest;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Integration test of the gRPC style: real Spring context, real gRPC server (in-process), real client stub
 * with a deadline, H2 database. Only the REST and SOAP clients (other services) are mocked.
 */
@SpringBootTest(properties = {"grpc.server.port=0", "grpc.server.in-process-name=order-test"})
@ActiveProfiles("local")
class OrderGrpcIntegrationTest {

    @MockBean
    private RestaurantClient restaurantClient;
    @MockBean
    private PaymentClient paymentClient;

    private ManagedChannel channel;
    private OrderServiceGrpc.OrderServiceBlockingStub stub;

    @BeforeEach
    void setUp() {
        channel = InProcessChannelBuilder.forName("order-test").directExecutor().build();
        // client-side deadline, as required by the project specification
        stub = OrderServiceGrpc.newBlockingStub(channel).withDeadlineAfter(10, TimeUnit.SECONDS);
        paymentReturns(new PaymentResult("TX-1", true, "Payment approved"));
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
    }

    private void paymentReturns(PaymentResult result) {
        when(paymentClient.process(any(), any(), any(), any(), any())).thenReturn(result);
    }

    private static DishDto dish(long id, boolean available) {
        return new DishDto(id, 10L, "Pizza", "desc", new BigDecimal("12.50"), available, "MAIN");
    }

    private static CreateOrderRequest request(long dishId, int quantity) {
        return CreateOrderRequest.newBuilder()
                .setCustomerId("customer-1")
                .setRestaurantId(10)
                .addItems(OrderItemRequest.newBuilder().setDishId(dishId).setQuantity(quantity))
                .setPaymentMethod(PaymentMethod.PAYMENT_METHOD_CARD)
                .setDeliveryAddress("Monastir")
                .build();
    }

    private OrderResponse createOrder(int quantity) {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, true)));
        return stub.createOrder(request(1, quantity));
    }

    private OrderResponse updateStatus(long orderId, OrderStatus status) {
        return stub.updateOrderStatus(UpdateOrderStatusRequest.newBuilder()
                .setOrderId(orderId).setNewStatus(status).build());
    }

    private static Status.Code codeOf(StatusRuntimeException e) {
        return e.getStatus().getCode();
    }

    @Test
    void createOrder_thenGetOrder_thenUpdateStatus() {
        OrderResponse created = createOrder(2);
        assertTrue(created.getOrderId() > 0);
        assertEquals(OrderStatus.ORDER_STATUS_CONFIRMED, created.getStatus());
        assertEquals("25.00", created.getTotalAmount());
        assertEquals("TX-1", created.getTransactionId());

        OrderResponse fetched = stub.getOrder(GetOrderRequest.newBuilder().setOrderId(created.getOrderId()).build());
        assertEquals(created.getOrderId(), fetched.getOrderId());

        assertEquals(OrderStatus.ORDER_STATUS_PREPARING,
                updateStatus(created.getOrderId(), OrderStatus.ORDER_STATUS_PREPARING).getStatus());
    }

    @Test
    void createOrder_paymentRejected_paymentFailed() {
        paymentReturns(new PaymentResult("TX-2", false, "limit exceeded"));
        assertEquals(OrderStatus.ORDER_STATUS_PAYMENT_FAILED, createOrder(1).getStatus());
    }

    @Test
    void createOrder_paymentServiceDown_orderKeptPending() {
        when(paymentClient.process(any(), any(), any(), any(), any()))
                .thenThrow(new DownstreamUnavailableException("payment-service", new RuntimeException("down")));
        assertEquals(OrderStatus.ORDER_STATUS_PENDING, createOrder(1).getStatus());
    }

    @Test
    void updateStatus_forbiddenTransition_failedPrecondition() {
        OrderResponse created = createOrder(1); // CONFIRMED
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> updateStatus(created.getOrderId(), OrderStatus.ORDER_STATUS_DELIVERED));
        assertEquals(Status.Code.FAILED_PRECONDITION, codeOf(e));
    }

    @Test
    void createOrder_unavailableDish_failedPrecondition() {
        when(restaurantClient.findDish(4L)).thenReturn(Optional.of(dish(4, false)));
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.createOrder(request(4, 1)));
        assertEquals(Status.Code.FAILED_PRECONDITION, codeOf(e));
    }

    @Test
    void createOrder_unknownDish_notFound() {
        when(restaurantClient.findDish(99L)).thenReturn(Optional.empty());
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.createOrder(request(99, 1)));
        assertEquals(Status.Code.NOT_FOUND, codeOf(e));
    }

    @Test
    void createOrder_noItems_invalidArgument() {
        CreateOrderRequest empty = CreateOrderRequest.newBuilder()
                .setCustomerId("customer-1").setRestaurantId(10)
                .setPaymentMethod(PaymentMethod.PAYMENT_METHOD_CARD).setDeliveryAddress("Monastir").build();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.createOrder(empty));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(e));
    }

    @Test
    void createOrder_restaurantCircuitOpen_unavailable() {
        when(restaurantClient.findDish(1L)).thenThrow(CallNotPermittedException
                .createCallNotPermittedException(CircuitBreaker.ofDefaults("restaurant")));
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.createOrder(request(1, 1)));
        assertEquals(Status.Code.UNAVAILABLE, codeOf(e));
    }

    @Test
    void getOrder_unknown_notFound() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> stub.getOrder(GetOrderRequest.newBuilder().setOrderId(424242).build()));
        assertEquals(Status.Code.NOT_FOUND, codeOf(e));
    }

    @Test
    void watchOrder_streamsEveryStatusChangeUntilDelivered() {
        long orderId = createOrder(1).getOrderId(); // CONFIRMED

        Iterator<OrderStatusUpdate> updates = stub.watchOrder(WatchOrderRequest.newBuilder().setOrderId(orderId).build());
        assertEquals(OrderStatus.ORDER_STATUS_CONFIRMED, updates.next().getStatus()); // current status first

        for (OrderStatus next : List.of(OrderStatus.ORDER_STATUS_PREPARING,
                OrderStatus.ORDER_STATUS_OUT_FOR_DELIVERY, OrderStatus.ORDER_STATUS_DELIVERED)) {
            updateStatus(orderId, next);
            assertEquals(next, updates.next().getStatus());
        }
        assertFalse(updates.hasNext()); // stream completed after the final status
    }
}
