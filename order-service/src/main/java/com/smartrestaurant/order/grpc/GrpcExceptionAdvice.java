package com.smartrestaurant.order.grpc;

import com.smartrestaurant.order.exception.DishNotFoundException;
import com.smartrestaurant.order.exception.DishUnavailableException;
import com.smartrestaurant.order.exception.DownstreamUnavailableException;
import com.smartrestaurant.order.exception.InvalidOrderException;
import com.smartrestaurant.order.exception.InvalidStatusTransitionException;
import com.smartrestaurant.order.exception.OrderNotFoundException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.grpc.Status;
import net.devh.boot.grpc.server.advice.GrpcAdvice;
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The gRPC equivalent of @RestControllerAdvice: one place that maps exceptions to gRPC status codes. */
@GrpcAdvice
public class GrpcExceptionAdvice {

    private static final Logger log = LoggerFactory.getLogger(GrpcExceptionAdvice.class);

    @GrpcExceptionHandler(InvalidOrderException.class)
    public Status handleInvalidOrder(InvalidOrderException e) {
        return Status.INVALID_ARGUMENT.withDescription(e.getMessage());
    }

    @GrpcExceptionHandler({OrderNotFoundException.class, DishNotFoundException.class})
    public Status handleNotFound(RuntimeException e) {
        return Status.NOT_FOUND.withDescription(e.getMessage());
    }

    @GrpcExceptionHandler({DishUnavailableException.class, InvalidStatusTransitionException.class})
    public Status handleFailedPrecondition(RuntimeException e) {
        return Status.FAILED_PRECONDITION.withDescription(e.getMessage());
    }

    @GrpcExceptionHandler(DownstreamUnavailableException.class)
    public Status handleDownstream(DownstreamUnavailableException e) {
        log.warn("Downstream service unavailable", e);
        return Status.UNAVAILABLE.withDescription(e.getMessage());
    }

    /** The restaurant circuit breaker is open: the call was not even tried, the service is considered down. */
    @GrpcExceptionHandler(CallNotPermittedException.class)
    public Status handleOpenCircuit(CallNotPermittedException e) {
        log.warn("Call rejected by an open circuit breaker: {}", e.getMessage());
        return Status.UNAVAILABLE.withDescription(e.getMessage());
    }

    @GrpcExceptionHandler(Exception.class)
    public Status handleUnexpected(Exception e) {
        log.error("Unexpected error", e);
        return Status.INTERNAL.withDescription("Internal error");
    }
}
