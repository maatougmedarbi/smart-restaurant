package com.smartrestaurant.order;

import com.smartrestaurant.order.client.DishDto;
import com.smartrestaurant.order.client.RestaurantClient;
import com.smartrestaurant.order.grpc.CreateOrderRequest;
import com.smartrestaurant.order.grpc.GetOrderRequest;
import com.smartrestaurant.order.grpc.OrderItemRequest;
import com.smartrestaurant.order.grpc.OrderResponse;
import com.smartrestaurant.order.grpc.OrderServiceGrpc;
import com.smartrestaurant.order.grpc.OrderStatus;
import com.smartrestaurant.order.grpc.PaymentMethod;
import com.smartrestaurant.order.grpc.UpdateOrderStatusRequest;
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
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Integration test of the gRPC style: the real Spring context, the real gRPC server (in-process),
 * a real gRPC client stub with a deadline, an H2 database. Only the Restaurant Service is mocked.
 */
@SpringBootTest(properties = {"grpc.server.port=0", "grpc.server.in-process-name=order-test"})
@ActiveProfiles("local")
class OrderGrpcIntegrationTest {

    @MockBean
    private RestaurantClient restaurantClient;

    private ManagedChannel channel;
    private OrderServiceGrpc.OrderServiceBlockingStub stub;

    @BeforeEach
    void setUp() {
        channel = InProcessChannelBuilder.forName("order-test").directExecutor().build();
        // client-side deadline, as required by the project specification
        stub = OrderServiceGrpc.newBlockingStub(channel).withDeadlineAfter(10, TimeUnit.SECONDS);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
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

    private static Status.Code codeOf(StatusRuntimeException e) {
        return e.getStatus().getCode();
    }

    @Test
    void createOrder_thenGetOrder_thenUpdateStatus() {
        when(restaurantClient.findDish(1L)).thenReturn(Optional.of(dish(1, true)));

        OrderResponse created = stub.createOrder(request(1, 2));
        assertTrue(created.getOrderId() > 0);
        assertEquals(OrderStatus.ORDER_STATUS_PENDING, created.getStatus());
        assertEquals("25.00", created.getTotalAmount());
        assertEquals(1, created.getItemsCount());

        OrderResponse fetched = stub.getOrder(GetOrderRequest.newBuilder().setOrderId(created.getOrderId()).build());
        assertEquals(created.getOrderId(), fetched.getOrderId());

        OrderResponse updated = stub.updateOrderStatus(UpdateOrderStatusRequest.newBuilder()
                .setOrderId(created.getOrderId()).setNewStatus(OrderStatus.ORDER_STATUS_CONFIRMED).build());
        assertEquals(OrderStatus.ORDER_STATUS_CONFIRMED, updated.getStatus());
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
    void getOrder_unknown_notFound() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> stub.getOrder(GetOrderRequest.newBuilder().setOrderId(424242).build()));
        assertEquals(Status.Code.NOT_FOUND, codeOf(e));
    }
}
