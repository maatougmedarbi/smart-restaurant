package com.smartrestaurant.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = "grpc.server.port=0")
@ActiveProfiles("local")
class OrderServiceApplicationTests {

    @Test
    void contextLoads() {
    }
}
