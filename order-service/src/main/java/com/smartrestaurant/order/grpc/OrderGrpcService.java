package com.smartrestaurant.order.grpc;

import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.service.OrderItemCommand;
import com.smartrestaurant.order.service.OrderService;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;

import java.util.List;

/**
 * gRPC entry point: translates protobuf messages to/from the business service.
 * Errors are thrown as exceptions and converted to gRPC status codes by GrpcExceptionAdvice.
 * WatchOrder (streaming) is added in a later step: until then it answers UNIMPLEMENTED.
 */
@GrpcService
public class OrderGrpcService extends OrderServiceGrpc.OrderServiceImplBase {

    private final OrderService orderService;

    public OrderGrpcService(OrderService orderService) {
        this.orderService = orderService;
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
}
