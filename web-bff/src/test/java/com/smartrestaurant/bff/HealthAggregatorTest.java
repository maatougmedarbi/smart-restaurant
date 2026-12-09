package com.smartrestaurant.bff;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartrestaurant.bff.system.HealthAggregator;
import com.smartrestaurant.bff.system.HealthAggregator.ServiceHealth;
import com.smartrestaurant.bff.system.HealthAggregator.SystemView;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Health aggregation against small fake services (JDK HTTP server): one healthy, one answering 503 DOWN,
 * one not listening at all. The dashboard must show each state and never fail itself.
 */
class HealthAggregatorTest {

    private HttpServer up;
    private HttpServer down;

    private static HttpServer server(int status, String body) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static String url(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static int closedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort(); // free port: nothing listens there once closed
        }
    }

    @BeforeEach
    void start() throws IOException {
        up = server(200, """
                {"status":"UP","circuitBreakers":{"payment":{"state":"OPEN","failureRate":"100.0%",
                 "failureRateThreshold":"50.0%","bufferedCalls":4,"failedCalls":4,"notPermittedCalls":2}}}""");
        down = server(503, "{\"status\":\"DOWN\"}");
    }

    @AfterEach
    void stop() {
        up.stop(0);
        down.stop(0);
    }

    @Test
    void eachServiceGetsItsOwnState_andTheCircuitBreakersAreRead() throws IOException {
        String nothing = "http://127.0.0.1:" + closedPort();
        // gateway and order-service healthy, restaurant-service DOWN (503), payment-service unreachable
        HealthAggregator aggregator = new HealthAggregator(new ObjectMapper(), 500, 1000,
                url(up), url(down), url(up), nothing);

        SystemView view = aggregator.check();

        assertEquals("DEGRADED", view.overall());
        assertEquals("UP", status(view, "web-bff"));
        assertEquals("UP", status(view, "api-gateway"));
        assertEquals("DOWN", status(view, "restaurant-service"));
        assertEquals("UP", status(view, "order-service"));
        assertEquals("DOWN", status(view, "payment-service"));
        assertEquals(1, view.circuitBreakers().size());
        assertEquals("OPEN", view.circuitBreakers().get(0).state());
        assertEquals(2, view.circuitBreakers().get(0).notPermittedCalls());
    }

    private static String status(SystemView view, String name) {
        return view.services().stream().filter(s -> s.name().equals(name)).map(ServiceHealth::status)
                .findFirst().orElseThrow();
    }
}
