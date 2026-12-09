package com.smartrestaurant.bff.system;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Aggregation done by the BFF for the dashboard: it asks every service for its health (Spring Boot Actuator,
 * or /healthz for the nginx gateway) in parallel, with short timeouts, plus the circuit breaker states of the
 * Order Service. The browser makes one call instead of six, and never talks to the services' Actuator itself.
 */
@Component
public class HealthAggregator {

    public record ServiceHealth(String name, String role, String status, long latencyMs, String detail) {
    }

    public record CircuitBreakerView(String name, String state, String failureRate, String failureRateThreshold,
                                     int bufferedCalls, int failedCalls, int notPermittedCalls) {
    }

    public record SystemView(String checkedAt, String overall, List<ServiceHealth> services,
                             List<CircuitBreakerView> circuitBreakers) {
    }

    private record Target(String name, String role, String url, boolean actuator) {
    }

    private final ObjectMapper objectMapper;
    private final RestClient http;
    private final List<Target> targets;
    private final String circuitBreakersUrl;
    private final ExecutorService pool = Executors.newFixedThreadPool(6);

    public HealthAggregator(ObjectMapper objectMapper,
                            @Value("${bff.health.connect-timeout-ms}") int connectTimeoutMs,
                            @Value("${bff.health.read-timeout-ms}") int readTimeoutMs,
                            @Value("${bff.health.gateway-url}") String gatewayUrl,
                            @Value("${bff.health.restaurant-url}") String restaurantUrl,
                            @Value("${bff.health.order-url}") String orderUrl,
                            @Value("${bff.health.payment-url}") String paymentUrl) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs); // explicit timeouts on every network call
        factory.setReadTimeout(readTimeoutMs);
        this.http = RestClient.builder().requestFactory(factory).build();
        this.targets = List.of(
                new Target("api-gateway", "API Gateway (nginx)", gatewayUrl + "/healthz", false),
                new Target("restaurant-service", "REST", restaurantUrl + "/actuator/health", true),
                new Target("order-service", "gRPC", orderUrl + "/actuator/health", true),
                new Target("payment-service", "SOAP", paymentUrl + "/actuator/health", true));
        this.circuitBreakersUrl = orderUrl + "/actuator/circuitbreakers";
    }

    public SystemView check() {
        List<CompletableFuture<ServiceHealth>> probes = targets.stream()
                .map(target -> CompletableFuture.supplyAsync(() -> probe(target), pool))
                .toList();
        CompletableFuture<List<CircuitBreakerView>> breakers = CompletableFuture.supplyAsync(this::circuitBreakers, pool);

        List<ServiceHealth> services = new ArrayList<>();
        services.add(new ServiceHealth("web-bff", "BFF", "UP", 0, "answering this request"));
        probes.forEach(probe -> services.add(probe.join()));
        boolean allUp = services.stream().allMatch(s -> "UP".equals(s.status()));
        return new SystemView(Instant.now().toString(), allUp ? "UP" : "DEGRADED", services, breakers.join());
    }

    private ServiceHealth probe(Target target) {
        long start = System.nanoTime();
        try {
            ResponseEntity<String> response = http.get().uri(target.url()).retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> { }) // a 503 DOWN is an answer, not a crash
                    .toEntity(String.class);
            long latency = (System.nanoTime() - start) / 1_000_000;
            String status;
            if (target.actuator()) {
                status = objectMapper.readTree(response.getBody() == null ? "{}" : response.getBody())
                        .path("status").asText("UNKNOWN");
            } else {
                status = response.getStatusCode().is2xxSuccessful() ? "UP" : "DOWN";
            }
            return new ServiceHealth(target.name(), target.role(), status, latency, "HTTP " + response.getStatusCode().value());
        } catch (Exception e) {
            long latency = (System.nanoTime() - start) / 1_000_000;
            return new ServiceHealth(target.name(), target.role(), "DOWN", latency, "unreachable");
        }
    }

    private List<CircuitBreakerView> circuitBreakers() {
        try {
            String body = http.get().uri(circuitBreakersUrl).retrieve().body(String.class);
            JsonNode all = objectMapper.readTree(body == null ? "{}" : body).path("circuitBreakers");
            List<CircuitBreakerView> result = new ArrayList<>();
            Iterator<Map.Entry<String, JsonNode>> fields = all.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode cb = entry.getValue();
                result.add(new CircuitBreakerView(entry.getKey(), cb.path("state").asText("UNKNOWN"),
                        cb.path("failureRate").asText(), cb.path("failureRateThreshold").asText(),
                        cb.path("bufferedCalls").asInt(), cb.path("failedCalls").asInt(),
                        cb.path("notPermittedCalls").asInt()));
            }
            return result;
        } catch (Exception e) {
            return List.of(); // Order Service unreachable: its health already says DOWN
        }
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }
}
