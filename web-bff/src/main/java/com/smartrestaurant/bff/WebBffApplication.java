package com.smartrestaurant.bff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Backend for Frontend of the web console (course, chapter 7).
 * A browser cannot call gRPC directly (it cannot read HTTP/2 trailers), so this service translates
 * HTTP/JSON into gRPC calls to the Order Service, with a client deadline, and relays the WatchOrder
 * stream as Server-Sent Events. It also aggregates the health of the services for the dashboard.
 * It holds no data: stateless.
 */
@SpringBootApplication
public class WebBffApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebBffApplication.class, args);
    }
}
