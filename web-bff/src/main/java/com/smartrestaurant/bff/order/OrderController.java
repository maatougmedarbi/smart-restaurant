package com.smartrestaurant.bff.order;

import com.smartrestaurant.bff.order.OrderDtos.CreateOrderBody;
import com.smartrestaurant.bff.order.OrderDtos.OrderView;
import com.smartrestaurant.bff.order.OrderDtos.StatusChangeBody;
import com.smartrestaurant.bff.error.InvalidRequestException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;

/**
 * Orders for the web console: each endpoint is one gRPC call to the Order Service.
 * Optional ?deadlineMs= sets the client deadline of that call. gRPC errors become HTTP codes in BffExceptionHandler.
 */
@RestController
@RequestMapping("/bff/v1/orders")
public class OrderController {

    private final OrderGrpcClient orderClient;

    public OrderController(OrderGrpcClient orderClient) {
        this.orderClient = orderClient;
    }

    /** CreateOrder (unary). 201 + Location, as a REST creation. */
    @PostMapping
    public ResponseEntity<OrderView> create(@RequestBody(required = false) CreateOrderBody body,
                                            @RequestParam(required = false) Long deadlineMs) {
        OrderView created = OrderMapping.toView(orderClient.createOrder(OrderMapping.toRequest(body), deadlineMs));
        return ResponseEntity.created(URI.create("/bff/v1/orders/" + created.orderId())).body(created);
    }

    /** GetOrder (unary). */
    @GetMapping("/{orderId}")
    public OrderView get(@PathVariable long orderId, @RequestParam(required = false) Long deadlineMs) {
        return OrderMapping.toView(orderClient.getOrder(orderId, deadlineMs));
    }

    /** UpdateOrderStatus (unary), body {"status":"PREPARING"}. */
    @PatchMapping("/{orderId}/status")
    public OrderView changeStatus(@PathVariable long orderId,
                                  @RequestBody(required = false) StatusChangeBody body,
                                  @RequestParam(required = false) Long deadlineMs) {
        if (body == null) {
            throw new InvalidRequestException("request body is required");
        }
        return OrderMapping.toView(orderClient.updateStatus(orderId, OrderMapping.orderStatus(body.status()), deadlineMs));
    }

    /** WatchOrder (server streaming) relayed as Server-Sent Events: events "status", then "end" or "error". */
    @GetMapping(path = "/{orderId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable long orderId) {
        SseEmitter emitter = new SseEmitter(orderClient.watchDeadlineMs());
        orderClient.watchOrder(orderId, new SseRelay(orderId, emitter));
        return emitter;
    }
}
