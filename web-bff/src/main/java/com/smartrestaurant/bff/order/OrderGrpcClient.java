package com.smartrestaurant.bff.order;

import com.smartrestaurant.bff.error.InvalidRequestException;
import com.smartrestaurant.order.grpc.CreateOrderRequest;
import com.smartrestaurant.order.grpc.GetOrderRequest;
import com.smartrestaurant.order.grpc.OrderResponse;
import com.smartrestaurant.order.grpc.OrderServiceGrpc;
import com.smartrestaurant.order.grpc.OrderStatus;
import com.smartrestaurant.order.grpc.OrderStatusUpdate;
import com.smartrestaurant.order.grpc.UpdateOrderStatusRequest;
import com.smartrestaurant.order.grpc.WatchOrderRequest;
import io.grpc.ManagedChannel;
import io.grpc.stub.ClientResponseObserver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * gRPC client of the Order Service (inter-service call: web-bff -> order-service).
 * Every call carries a client deadline: the default one, or the one chosen by the browser (?deadlineMs=).
 * When it expires, gRPC ends the call with DEADLINE_EXCEEDED (the BFF answers 504).
 */
@Component
public class OrderGrpcClient {

    private final OrderServiceGrpc.OrderServiceBlockingStub blockingStub;
    private final OrderServiceGrpc.OrderServiceStub asyncStub;
    private final long defaultDeadlineMs;
    private final long minDeadlineMs;
    private final long maxDeadlineMs;
    private final long watchDeadlineMs;

    public OrderGrpcClient(ManagedChannel orderChannel,
                           @Value("${bff.grpc.deadline-ms}") long defaultDeadlineMs,
                           @Value("${bff.grpc.min-deadline-ms}") long minDeadlineMs,
                           @Value("${bff.grpc.max-deadline-ms}") long maxDeadlineMs,
                           @Value("${bff.grpc.watch-deadline-ms}") long watchDeadlineMs) {
        this.blockingStub = OrderServiceGrpc.newBlockingStub(orderChannel);
        this.asyncStub = OrderServiceGrpc.newStub(orderChannel);
        this.defaultDeadlineMs = defaultDeadlineMs;
        this.minDeadlineMs = minDeadlineMs;
        this.maxDeadlineMs = maxDeadlineMs;
        this.watchDeadlineMs = watchDeadlineMs;
    }

    public OrderResponse createOrder(CreateOrderRequest request, Long deadlineMs) {
        return withDeadline(deadlineMs).createOrder(request);
    }

    public OrderResponse getOrder(long orderId, Long deadlineMs) {
        return withDeadline(deadlineMs).getOrder(GetOrderRequest.newBuilder().setOrderId(orderId).build());
    }

    public OrderResponse updateStatus(long orderId, OrderStatus status, Long deadlineMs) {
        return withDeadline(deadlineMs).updateOrderStatus(UpdateOrderStatusRequest.newBuilder()
                .setOrderId(orderId).setNewStatus(status).build());
    }

    /** Server streaming: the observer receives each status change until the order reaches a final status. */
    public void watchOrder(long orderId, ClientResponseObserver<WatchOrderRequest, OrderStatusUpdate> observer) {
        asyncStub.withDeadlineAfter(watchDeadlineMs, TimeUnit.MILLISECONDS)
                .watchOrder(WatchOrderRequest.newBuilder().setOrderId(orderId).build(), observer);
    }

    public long watchDeadlineMs() {
        return watchDeadlineMs;
    }

    /** @return the deadline to use, in milliseconds (the default one when the browser did not choose). */
    public long resolveDeadline(Long requestedMs) {
        if (requestedMs == null) {
            return defaultDeadlineMs;
        }
        if (requestedMs < minDeadlineMs || requestedMs > maxDeadlineMs) {
            throw new InvalidRequestException(
                    "deadlineMs must be between " + minDeadlineMs + " and " + maxDeadlineMs);
        }
        return requestedMs;
    }

    private OrderServiceGrpc.OrderServiceBlockingStub withDeadline(Long requestedMs) {
        return blockingStub.withDeadlineAfter(resolveDeadline(requestedMs), TimeUnit.MILLISECONDS);
    }
}
