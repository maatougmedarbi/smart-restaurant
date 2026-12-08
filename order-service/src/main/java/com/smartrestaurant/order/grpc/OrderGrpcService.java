package com.smartrestaurant.order.grpc;

import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.service.OrderEventPublisher;
import com.smartrestaurant.order.service.OrderItemCommand;
import com.smartrestaurant.order.service.OrderService;
import com.smartrestaurant.order.service.OrderStatusEvent;
import com.smartrestaurant.order.service.OrderStatusListener;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;

import java.util.List;

/**
 * gRPC entry point: translates protobuf messages to/from the business service.
 * Errors are thrown as exceptions and converted to gRPC status codes by GrpcExceptionAdvice.
 */
@GrpcService
public class OrderGrpcService extends OrderServiceGrpc.OrderServiceImplBase {

    private final OrderService orderService;
    private final OrderEventPublisher eventPublisher;

    public OrderGrpcService(OrderService orderService, OrderEventPublisher eventPublisher) {
        this.orderService = orderService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void createOrder(CreateOrderRequest request, StreamObserver<OrderResponse> responseObserver) {
        List<OrderItemCommand> items = request.getItemsList().stream()
                .map(i -> new OrderItemCommand(i.getDishId(), i.getQuantity()))
                .toList();
        CustomerOrder order = orderService.createOrder(
                request.getCustomerId(),
                request.getRestaurantId(),
                items,
                OrderMapper.toDomain(request.getPaymentMethod()),
                request.getDeliveryAddress());
        responseObserver.onNext(OrderMapper.toProto(order));
        responseObserver.onCompleted();
    }

    @Override
    public void getOrder(GetOrderRequest request, StreamObserver<OrderResponse> responseObserver) {
        CustomerOrder order = orderService.getOrder(request.getOrderId());
        responseObserver.onNext(OrderMapper.toProto(order));
        responseObserver.onCompleted();
    }

    @Override
    public void updateOrderStatus(UpdateOrderStatusRequest request, StreamObserver<OrderResponse> responseObserver) {
        CustomerOrder order = orderService.updateStatus(
                request.getOrderId(), OrderMapper.toDomain(request.getNewStatus()));
        responseObserver.onNext(OrderMapper.toProto(order));
        responseObserver.onCompleted();
    }

    /** Server streaming: sends the current status, then every change, until the order reaches a final status. */
    @Override
    public void watchOrder(WatchOrderRequest request, StreamObserver<OrderStatusUpdate> responseObserver) {
        long orderId = request.getOrderId();
        CustomerOrder current = orderService.getOrder(orderId); // NOT_FOUND if unknown

        Watcher watcher = new Watcher((ServerCallStreamObserver<OrderStatusUpdate>) responseObserver);
        watcher.unsubscribe = eventPublisher.subscribe(orderId, watcher);
        ((ServerCallStreamObserver<OrderStatusUpdate>) responseObserver).setOnCancelHandler(watcher::close);
        watcher.onStatus(OrderStatusEvent.of(current));
    }

    /** One watcher per open stream. StreamObserver is not thread-safe, so every method is synchronized. */
    private static final class Watcher implements OrderStatusListener {

        private final ServerCallStreamObserver<OrderStatusUpdate> observer;
        private Runnable unsubscribe = () -> { };
        private boolean closed;

        Watcher(ServerCallStreamObserver<OrderStatusUpdate> observer) {
            this.observer = observer;
        }

        @Override
        public synchronized void onStatus(OrderStatusEvent event) {
            if (closed || observer.isCancelled()) {
                return;
            }
            observer.onNext(OrderMapper.toUpdate(event));
            if (event.status().isFinal()) {
                close();
                observer.onCompleted();
            }
        }

        synchronized void close() {
            closed = true;
            unsubscribe.run();
        }
    }
}
