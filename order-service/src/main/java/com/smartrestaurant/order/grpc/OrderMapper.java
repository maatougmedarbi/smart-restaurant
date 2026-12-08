package com.smartrestaurant.order.grpc;

import com.google.protobuf.Timestamp;
import com.smartrestaurant.order.exception.InvalidOrderException;
import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderLine;
import com.smartrestaurant.order.model.OrderStatus;
import com.smartrestaurant.order.model.PaymentMethod;
import com.smartrestaurant.order.service.OrderStatusEvent;

import java.time.Instant;

/**
 * Converts between the domain model and the generated protobuf classes.
 * Generated enums share their simple names with ours, so they are written in full.
 */
public final class OrderMapper {

    private OrderMapper() {
    }

    public static OrderResponse toProto(CustomerOrder order) {
        OrderResponse.Builder builder = OrderResponse.newBuilder()
                .setOrderId(order.getId())
                .setCustomerId(order.getCustomerId())
                .setRestaurantId(order.getRestaurantId())
                .setTotalAmount(order.getTotalAmount().toPlainString())
                .setCurrency(order.getCurrency())
                .setStatus(toProto(order.getStatus()))
                .setTransactionId(order.getTransactionId() == null ? "" : order.getTransactionId())
                .setStatusMessage(order.getStatusMessage() == null ? "" : order.getStatusMessage())
                .setCreatedAt(toTimestamp(order.getCreatedAt()))
                .setDeliveryAddress(order.getDeliveryAddress());
        for (OrderLine line : order.getItems()) {
            builder.addItems(com.smartrestaurant.order.grpc.OrderItem.newBuilder()
                    .setDishId(line.getDishId())
                    .setName(line.getName())
                    .setQuantity(line.getQuantity())
                    .setUnitPrice(line.getUnitPrice().toPlainString())
                    .build());
        }
        return builder.build();
    }

    public static Timestamp toTimestamp(Instant instant) {
        return Timestamp.newBuilder().setSeconds(instant.getEpochSecond()).setNanos(instant.getNano()).build();
    }

    public static com.smartrestaurant.order.grpc.OrderStatus toProto(OrderStatus status) {
        return switch (status) {
            case PENDING -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_PENDING;
            case CONFIRMED -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_CONFIRMED;
            case PREPARING -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_PREPARING;
            case OUT_FOR_DELIVERY -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_OUT_FOR_DELIVERY;
            case DELIVERED -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_DELIVERED;
            case PAYMENT_FAILED -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_PAYMENT_FAILED;
            case CANCELLED -> com.smartrestaurant.order.grpc.OrderStatus.ORDER_STATUS_CANCELLED;
        };
    }

    public static OrderStatus toDomain(com.smartrestaurant.order.grpc.OrderStatus status) {
        return switch (status) {
            case ORDER_STATUS_PENDING -> OrderStatus.PENDING;
            case ORDER_STATUS_CONFIRMED -> OrderStatus.CONFIRMED;
            case ORDER_STATUS_PREPARING -> OrderStatus.PREPARING;
            case ORDER_STATUS_OUT_FOR_DELIVERY -> OrderStatus.OUT_FOR_DELIVERY;
            case ORDER_STATUS_DELIVERED -> OrderStatus.DELIVERED;
            case ORDER_STATUS_PAYMENT_FAILED -> OrderStatus.PAYMENT_FAILED;
            case ORDER_STATUS_CANCELLED -> OrderStatus.CANCELLED;
            default -> throw new InvalidOrderException("new_status is required");
        };
    }

    public static PaymentMethod toDomain(com.smartrestaurant.order.grpc.PaymentMethod method) {
        return switch (method) {
            case PAYMENT_METHOD_CARD -> PaymentMethod.CARD;
            case PAYMENT_METHOD_CASH -> PaymentMethod.CASH;
            case PAYMENT_METHOD_WALLET -> PaymentMethod.WALLET;
            default -> throw new InvalidOrderException("payment_method is required");
        };
    }

    public static OrderStatusUpdate toUpdate(OrderStatusEvent event) {
        return OrderStatusUpdate.newBuilder()
                .setOrderId(event.orderId())
                .setStatus(toProto(event.status()))
                .setMessage(event.message() == null ? "" : event.message())
                .setChangedAt(toTimestamp(event.at()))
                .build();
    }
}
