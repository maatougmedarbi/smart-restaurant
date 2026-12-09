package com.smartrestaurant.bff.order;

import com.smartrestaurant.bff.order.OrderDtos.StreamErrorView;
import com.smartrestaurant.order.grpc.OrderStatusUpdate;
import com.smartrestaurant.order.grpc.WatchOrderRequest;
import io.grpc.Status;
import io.grpc.stub.ClientCallStreamObserver;
import io.grpc.stub.ClientResponseObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

/**
 * Relays a gRPC WatchOrder stream to the browser as Server-Sent Events:
 * "status" for each update, "end" when the server completes the stream, "error" if it fails.
 * When the browser leaves (or the SSE times out), the gRPC call is cancelled so nothing keeps running.
 */
class SseRelay implements ClientResponseObserver<WatchOrderRequest, OrderStatusUpdate> {

    private static final Logger log = LoggerFactory.getLogger(SseRelay.class);

    private final long orderId;
    private final SseEmitter emitter;
    private volatile ClientCallStreamObserver<WatchOrderRequest> call;

    SseRelay(long orderId, SseEmitter emitter) {
        this.orderId = orderId;
        this.emitter = emitter;
    }

    @Override
    public void beforeStart(ClientCallStreamObserver<WatchOrderRequest> requestStream) {
        this.call = requestStream;
        emitter.onCompletion(() -> cancel("SSE completed"));
        emitter.onTimeout(() -> cancel("SSE timed out"));
        emitter.onError(e -> cancel("browser disconnected"));
    }

    @Override
    public void onNext(OrderStatusUpdate update) {
        send("status", OrderMapping.toView(update));
    }

    @Override
    public void onError(Throwable t) {
        Status status = Status.fromThrowable(t);
        if (status.getCode() == Status.Code.CANCELLED) {
            return; // cancelled by us because the browser left: nothing to tell
        }
        log.info("WatchOrder {} ended with {}", orderId, status.getCode());
        send("error", new StreamErrorView(status.getCode().name(), status.getDescription()));
        emitter.complete();
    }

    @Override
    public void onCompleted() {
        send("end", Map.of("orderId", orderId));
        emitter.complete();
    }

    private void send(String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            cancel("browser gone");
        }
    }

    private void cancel(String reason) {
        ClientCallStreamObserver<WatchOrderRequest> current = call;
        if (current != null) {
            current.cancel(reason, null); // no effect if the call is already finished
        }
    }
}
