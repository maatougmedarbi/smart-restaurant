package com.smartrestaurant.order.grpc;

import net.devh.boot.grpc.server.service.GrpcService;

/**
 * gRPC entry point of the Order Service.
 *
 * For now it implements no RPC: every call answers UNIMPLEMENTED, which proves the
 * gRPC server is up and the contract (order.proto) is loaded. The four RPCs
 * (CreateOrder, GetOrder, UpdateOrderStatus, WatchOrder) are added in the next steps.
 */
@GrpcService
public class OrderGrpcService extends OrderServiceGrpc.OrderServiceImplBase {
}
