package com.smartrestaurant.bff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test of the BFF: real HTTP server on a random port, real gRPC client and channel,
 * and a fake Order Service on a real gRPC server (random port). Checks the JSON -> gRPC translation,
 * the gRPC -> HTTP error mapping, the client deadline and the SSE relay of the WatchOrder stream.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderBffIntegrationTest {

    private static final Server fakeOrderService = startFakeOrderService();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper json;

    private static Server startFakeOrderService() {
        try {
            return Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create())
                    .addService(new FakeOrderService()).build().start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void orderServiceAddress(DynamicPropertyRegistry registry) {
        registry.add("order.grpc.target", () -> "localhost:" + fakeOrderService.getPort());
    }

    @AfterAll
    static void stop() {
        fakeOrderService.shutdownNow();
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String order(String customer, int dishId) {
        return """
                {"customerId":"%s","restaurantId":1,"items":[{"dishId":%d,"quantity":2}],
                 "paymentMethod":"CARD","deliveryAddress":"Monastir"}""".formatted(customer, dishId);
    }

    private JsonNode read(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body());
    }

    @Test
    void createOrder_201_withLocation_andShortEnumNames() throws Exception {
        HttpResponse<String> response = send("POST", "/bff/v1/orders", order("C-100", 1));

        assertEquals(201, response.statusCode());
        assertEquals("/bff/v1/orders/1", response.headers().firstValue("Location").orElse(""));
        JsonNode body = read(response);
        assertEquals("CONFIRMED", body.get("status").asText());
        assertEquals("25.00", body.get("totalAmount").asText());
        assertEquals("Margherita", body.get("items").get(0).get("name").asText());
        assertEquals("TX-1", body.get("transactionId").asText());
    }

    @Test
    void grpcFailedPrecondition_becomes409_andKeepsTheGrpcCode() throws Exception {
        HttpResponse<String> response = send("POST", "/bff/v1/orders", order("C-100", 4));

        assertEquals(409, response.statusCode());
        JsonNode body = read(response);
        assertEquals("FAILED_PRECONDITION", body.get("grpcStatus").asText());
        assertEquals("Dish 4 is not available", body.get("message").asText());
    }

    @Test
    void grpcInvalidArgument_becomes400() throws Exception {
        HttpResponse<String> response = send("POST", "/bff/v1/orders",
                "{\"customerId\":\"C-100\",\"restaurantId\":1,\"items\":[],\"paymentMethod\":\"CARD\"}");
        assertEquals(400, response.statusCode());
        assertEquals("INVALID_ARGUMENT", read(response).get("grpcStatus").asText());
    }

    @Test
    void shortClientDeadline_slowServer_504DeadlineExceeded() throws Exception {
        HttpResponse<String> response = send("POST", "/bff/v1/orders?deadlineMs=300", order("SLOW", 1));

        assertEquals(504, response.statusCode());
        assertEquals("DEADLINE_EXCEEDED", read(response).get("grpcStatus").asText());
    }

    @Test
    void invalidInputs_400_withoutGrpcCode() throws Exception {
        HttpResponse<String> badMethod = send("POST", "/bff/v1/orders", order("C-100", 1).replace("CARD", "BITCOIN"));
        assertEquals(400, badMethod.statusCode());
        assertTrue(read(badMethod).get("grpcStatus").isNull());

        assertEquals(400, send("POST", "/bff/v1/orders?deadlineMs=5", order("C-100", 1)).statusCode());
        assertEquals(400, send("POST", "/bff/v1/orders", "{not json").statusCode());
        assertEquals(400, send("PATCH", "/bff/v1/orders/1/status", "{\"status\":\"FLYING\"}").statusCode());
        assertEquals(400, send("GET", "/bff/v1/orders/abc", null).statusCode());
    }

    @Test
    void getOrder_found_andUnknown404() throws Exception {
        assertEquals(200, send("GET", "/bff/v1/orders/1", null).statusCode());

        HttpResponse<String> unknown = send("GET", "/bff/v1/orders/77", null);
        assertEquals(404, unknown.statusCode());
        assertEquals("NOT_FOUND", read(unknown).get("grpcStatus").asText());
    }

    @Test
    void changeStatus_allowed200_forbidden409() throws Exception {
        HttpResponse<String> ok = send("PATCH", "/bff/v1/orders/1/status", "{\"status\":\"PREPARING\"}");
        assertEquals(200, ok.statusCode());
        assertEquals("PREPARING", read(ok).get("status").asText());

        assertEquals(409, send("PATCH", "/bff/v1/orders/1/status", "{\"status\":\"DELIVERED\"}").statusCode());
    }

    @Test
    void watchOrder_isRelayedAsServerSentEvents_untilEnd() throws Exception {
        HttpResponse<String> response = send("GET", "/bff/v1/orders/1/events", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/event-stream"));
        List<String> events = response.body().lines().filter(l -> l.startsWith("event:")).collect(Collectors.toList());
        assertEquals(List.of("event:status", "event:status", "event:status", "event:end"), events);
        assertTrue(response.body().contains("\"status\":\"DELIVERED\""));
    }

    @Test
    void watchOrder_unknownOrder_sendsAnErrorEvent() throws Exception {
        HttpResponse<String> response = send("GET", "/bff/v1/orders/77/events", null);

        assertTrue(response.body().contains("event:error"));
        assertTrue(response.body().contains("\"grpcStatus\":\"NOT_FOUND\""));
    }
}
