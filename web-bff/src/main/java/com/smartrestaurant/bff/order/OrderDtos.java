package com.smartrestaurant.bff.order;

import java.util.List;

/** JSON shapes of the BFF order API (what the browser sends and receives). */
public final class OrderDtos {

    private OrderDtos() {
    }

    /** Body of POST /bff/v1/orders. Business validation is done by the Order Service (single source of truth). */
    public record CreateOrderBody(String customerId, Long restaurantId, List<OrderItemBody> items,
                                  String paymentMethod, String deliveryAddress) {
    }

    public record OrderItemBody(Long dishId, Integer quantity) {
    }

    /** Body of PATCH /bff/v1/orders/{id}/status, e.g. {"status":"PREPARING"}. */
    public record StatusChangeBody(String status) {
    }

    public record OrderView(long orderId, String customerId, long restaurantId, List<OrderItemView> items,
                            String totalAmount, String currency, String status, String transactionId,
                            String statusMessage, String createdAt, String deliveryAddress) {
    }

    public record OrderItemView(long dishId, String name, int quantity, String unitPrice) {
    }

    /** One status change pushed by WatchOrder, sent to the browser as an SSE "status" event. */
    public record StatusEventView(long orderId, String status, String message, String changedAt) {
    }

    /** SSE "error" event: the gRPC stream ended with an error. */
    public record StreamErrorView(String grpcStatus, String message) {
    }
}
