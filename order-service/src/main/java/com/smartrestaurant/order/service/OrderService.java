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
import com.smartrestaurant.order.exception.OrderNotFoundException;
import com.smartrestaurant.order.exception.PaymentFaultException;
import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderLine;
import com.smartrestaurant.order.model.OrderStatus;
import com.smartrestaurant.order.model.PaymentMethod;
import com.smartrestaurant.order.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/** Business logic of the Order Service. It knows nothing about gRPC. */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final RestaurantClient restaurantClient;
    private final PaymentClient paymentClient;
    private final OrderEventPublisher eventPublisher;

    public OrderService(OrderRepository orderRepository, RestaurantClient restaurantClient,
                        PaymentClient paymentClient, OrderEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.restaurantClient = restaurantClient;
        this.paymentClient = paymentClient;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 1. validates the request, 2. checks every dish with the Restaurant Service (REST),
     * 3. stores the order as PENDING, 4. asks the Payment Service (SOAP) and updates the status.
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

        // saved first: the order id is the payment reference (and the idempotency key of the Payment Service)
        CustomerOrder saved = orderRepository.save(order);
        applyPayment(saved);
        CustomerOrder result = orderRepository.save(saved);
        eventPublisher.publish(OrderStatusEvent.of(result));
        return result;
    }

    private void applyPayment(CustomerOrder order) {
        try {
            PaymentResult payment = paymentClient.process(order.getId(), order.getCustomerId(),
                    order.getTotalAmount(), order.getCurrency(), order.getPaymentMethod());
            if (payment.deferred()) {
                // fallback of the circuit breaker: the order is not lost, it stays PENDING
                order.changeStatus(OrderStatus.PENDING, "Payment service unavailable, order kept pending");
                return;
            }
            order.setTransactionId(payment.transactionId());
            if (payment.approved()) {
                order.changeStatus(OrderStatus.CONFIRMED, "Payment approved");
            } else {
                order.changeStatus(OrderStatus.PAYMENT_FAILED, shorten(rejectionMessage(payment.message())));
            }
        } catch (PaymentFaultException e) {
            order.changeStatus(OrderStatus.PAYMENT_FAILED, shorten("Payment error: " + e.getMessage()));
        } catch (DownstreamUnavailableException e) {
            // degraded mode: the order is not lost, it stays PENDING
            log.warn("Payment service unavailable for order {}", order.getId(), e);
            order.changeStatus(OrderStatus.PENDING, "Payment service unavailable, order kept pending");
        }
    }

    /**
     * Retries the payment of the orders left PENDING because the Payment Service was unavailable
     * (called regularly by {@link PendingPaymentRetryJob}). Safe: the Payment Service is idempotent by orderId,
     * so an order that was in fact already paid gets its stored transaction back and is never charged twice.
     * Not @Transactional on purpose: no DB connection is held during the SOAP calls.
     *
     * @param createdBefore only orders created before this time (leaves alone the orders still being created)
     * @return the number of orders whose status changed
     */
    public int retryPendingPayments(Instant createdBefore) {
        int changed = 0;
        for (CustomerOrder order : orderRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(
                OrderStatus.PENDING, createdBefore)) {
            applyPayment(order);
            if (order.getStatus() == OrderStatus.PENDING) {
                // Payment Service still unavailable: no need to try the other orders now, wait for the next round
                break;
            }
            if (!isStillPending(order.getId())) {
                // the order changed meanwhile (for example it was cancelled): do not overwrite it
                log.warn("Order {} is no longer pending, payment retry result ignored", order.getId());
                continue;
            }
            CustomerOrder saved = orderRepository.save(order);
            eventPublisher.publish(OrderStatusEvent.of(saved));
            log.info("Pending order {} retried: {}", saved.getId(), saved.getStatus());
            changed++;
        }
        return changed;
    }

    private boolean isStillPending(long orderId) {
        return orderRepository.findById(orderId)
                .map(current -> current.getStatus() == OrderStatus.PENDING)
                .orElse(false);
    }

    /** The Payment Service already starts its message with "Payment rejected": do not add the prefix twice. */
    private static String rejectionMessage(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Payment rejected";
        }
        return reason.startsWith("Payment rejected") ? reason : "Payment rejected: " + reason;
    }

    private static String shorten(String text) {
        return text.length() <= 255 ? text : text.substring(0, 255);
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
        CustomerOrder saved = orderRepository.save(order);
        eventPublisher.publish(OrderStatusEvent.of(saved));
        return saved;
    }
}
