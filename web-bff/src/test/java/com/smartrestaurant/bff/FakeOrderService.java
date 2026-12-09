package com.smartrestaurant.bff;

import com.google.protobuf.Timestamp;
import com.smartrestaurant.order.grpc.CreateOrderRequest;
import com.smartrestaurant.order.grpc.GetOrderRequest;
import com.smartrestaurant.order.grpc.OrderItem;
import com.smartrestaurant.order.grpc.OrderResponse;
import com.smartrestaurant.order.grpc.OrderServiceGrpc;
import com.smartrestaurant.order.grpc.OrderStatus;
import com.smartrestaurant.order.grpc.OrderStatusUpdate;
import com.smartrestaurant.order.grpc.UpdateOrderStatusRequest;
import com.smartrestaurant.order.grpc.WatchOrderRequest;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;

/**
 * Stand-in for the Order Service in the BFF tests: answers like the real one for a few known inputs.
 * Order 1 exists; dish 4 is unavailable; customer "SLOW" takes 2 s (to test the client deadline).
 */
class FakeOrderService extends OrderServiceGrpc.OrderServiceImplBase {

    static OrderResponse order(OrderStatus status) {
        return OrderResponse.newBuilder()
                .setOrderId(1).setCustomerId("C-100").setRestaurantId(1)
                .addItems(OrderItem.newBuilder().setDishId(1).setName("Margherita").setQuantity(2).setUnitPrice("12.50"))
                .setTotalAmount("25.00").setCurrency("TND").setStatus(status)
                .setTransactionId("TX-1").setStatusMessage("Payment approved")
                .setCreatedAt(Timestamp.newBuilder().setSeconds(1_765_000_000L))
                .setDeliveryAddress("Monastir")
                .build();
    }

    @Override
    public void createOrder(CreateOrderRequest request, StreamObserver<OrderResponse> response) {
        if (request.getItemsCount() == 0) {
            response.onError(Status.INVALID_ARGUMENT.withDescription("an order needs at least one item").asRuntimeException());
            return;
        }
        if (request.getItems(0).getDishId() == 4) {
            response.onError(Status.FAILED_PRECONDITION.withDescription("Dish 4 is not available").asRuntimeException());
            return;
        }
        if (request.getCustomerId().equals("SLOW")) {
            sleep(2000);
        }
        response.onNext(order(OrderStatus.ORDER_STATUS_CONFIRMED));
        response.onCompleted();
    }

    @Override
    public void getOrder(GetOrderRequest request, StreamObserver<OrderResponse> response) {
        if (request.getOrderId() != 1) {
            response.onError(Status.NOT_FOUND.withDescription("Order " + request.getOrderId() + " not found").asRuntimeException());
            return;
        }
        response.onNext(order(OrderStatus.ORDER_STATUS_CONFIRMED));
        response.onCompleted();
    }

    @Override
    public void updateOrderStatus(UpdateOrderStatusRequest request, StreamObserver<OrderResponse> response) {
        if (request.getNewStatus() != OrderStatus.ORDER_STATUS_PREPARING) {
            response.onError(Status.FAILED_PRECONDITION
                    .withDescription("Cannot change order 1 from CONFIRMED to " + request.getNewStatus()).asRuntimeException());
            return;
        }
        response.onNext(order(OrderStatus.ORDER_STATUS_PREPARING));
        response.onCompleted();
    }

    @Override
    public void watchOrder(WatchOrderRequest request, StreamObserver<OrderStatusUpdate> response) {
        if (request.getOrderId() != 1) {
            response.onError(Status.NOT_FOUND.withDescription("Order " + request.getOrderId() + " not found").asRuntimeException());
            return;
        }
        for (OrderStatus status : new OrderStatus[]{OrderStatus.ORDER_STATUS_CONFIRMED,
                OrderStatus.ORDER_STATUS_PREPARING, OrderStatus.ORDER_STATUS_DELIVERED}) {
            response.onNext(OrderStatusUpdate.newBuilder().setOrderId(1).setStatus(status)
                    .setMessage("now " + status).setChangedAt(Timestamp.newBuilder().setSeconds(1_765_000_000L)).build());
        }
        response.onCompleted();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
