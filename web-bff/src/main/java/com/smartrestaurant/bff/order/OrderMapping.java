package com.smartrestaurant.bff.order;

import com.google.protobuf.Timestamp;
import com.smartrestaurant.bff.error.InvalidRequestException;
import com.smartrestaurant.bff.order.OrderDtos.CreateOrderBody;
import com.smartrestaurant.bff.order.OrderDtos.OrderItemBody;
import com.smartrestaurant.bff.order.OrderDtos.OrderItemView;
import com.smartrestaurant.bff.order.OrderDtos.OrderView;
import com.smartrestaurant.bff.order.OrderDtos.StatusEventView;
import com.smartrestaurant.order.grpc.CreateOrderRequest;
import com.smartrestaurant.order.grpc.OrderItemRequest;
import com.smartrestaurant.order.grpc.OrderResponse;
import com.smartrestaurant.order.grpc.OrderStatus;
import com.smartrestaurant.order.grpc.OrderStatusUpdate;
import com.smartrestaurant.order.grpc.PaymentMethod;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * JSON <-> Protocol Buffers translation. Enum names are shortened for the browser
 * (ORDER_STATUS_CONFIRMED <-> CONFIRMED, PAYMENT_METHOD_CARD <-> CARD). Null-safe: a missing field becomes
 * the proto default, so the Order Service answers INVALID_ARGUMENT as for any other client.
 */
final class OrderMapping {

    private static final String STATUS_PREFIX = "ORDER_STATUS_";
    private static final String METHOD_PREFIX = "PAYMENT_METHOD_";

    private OrderMapping() {
    }

    static CreateOrderRequest toRequest(CreateOrderBody body) {
        if (body == null) {
            throw new InvalidRequestException("request body is required");
        }
        CreateOrderRequest.Builder request = CreateOrderRequest.newBuilder()
                .setCustomerId(orEmpty(body.customerId()))
                .setRestaurantId(body.restaurantId() == null ? 0 : body.restaurantId())
                .setPaymentMethod(paymentMethod(body.paymentMethod()))
                .setDeliveryAddress(orEmpty(body.deliveryAddress()));
        List<OrderItemBody> items = body.items() == null ? List.of() : body.items();
        for (OrderItemBody item : items) {
            if (item == null) {
                continue;
            }
            request.addItems(OrderItemRequest.newBuilder()
                    .setDishId(item.dishId() == null ? 0 : item.dishId())
                    .setQuantity(item.quantity() == null ? 0 : item.quantity()));
        }
        return request.build();
    }

    static PaymentMethod paymentMethod(String name) {
        if (name == null || name.isBlank()) {
            return PaymentMethod.PAYMENT_METHOD_UNSPECIFIED; // the Order Service answers INVALID_ARGUMENT
        }
        try {
            return PaymentMethod.valueOf(METHOD_PREFIX + name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("paymentMethod must be one of CARD, CASH, WALLET");
        }
    }

    static OrderStatus orderStatus(String name) {
        if (name != null && !name.isBlank()) {
            try {
                OrderStatus status = OrderStatus.valueOf(STATUS_PREFIX + name.trim().toUpperCase());
                if (status != OrderStatus.ORDER_STATUS_UNSPECIFIED) {
                    return status;
                }
            } catch (IllegalArgumentException e) {
                // reported below
            }
        }
        throw new InvalidRequestException("status must be one of " + Arrays.stream(OrderStatus.values())
                .filter(s -> s != OrderStatus.ORDER_STATUS_UNSPECIFIED && s != OrderStatus.UNRECOGNIZED)
                .map(OrderMapping::shortName).toList());
    }

    static OrderView toView(OrderResponse o) {
        List<OrderItemView> items = o.getItemsList().stream()
                .map(i -> new OrderItemView(i.getDishId(), i.getName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderView(o.getOrderId(), o.getCustomerId(), o.getRestaurantId(), items, o.getTotalAmount(),
                o.getCurrency(), shortName(o.getStatus()), emptyToNull(o.getTransactionId()),
                emptyToNull(o.getStatusMessage()), iso(o.hasCreatedAt() ? o.getCreatedAt() : null),
                o.getDeliveryAddress());
    }

    static StatusEventView toView(OrderStatusUpdate u) {
        return new StatusEventView(u.getOrderId(), shortName(u.getStatus()), u.getMessage(),
                iso(u.hasChangedAt() ? u.getChangedAt() : null));
    }

    static String shortName(OrderStatus status) {
        String name = status.name();
        return name.startsWith(STATUS_PREFIX) ? name.substring(STATUS_PREFIX.length()) : name;
    }

    private static String iso(Timestamp t) {
        return t == null ? null : Instant.ofEpochSecond(t.getSeconds(), t.getNanos()).toString();
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
