package com.smartrestaurant.bff.config;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One shared gRPC channel to the Order Service (a channel is thread-safe and reused by every call). */
@Configuration
public class GrpcClientConfig {

    @Bean(destroyMethod = "shutdownNow")
    public ManagedChannel orderChannel(@Value("${order.grpc.target}") String target) {
        // plaintext inside the Docker network; the address is a Docker DNS name (order-service:9090)
        return ManagedChannelBuilder.forTarget(target).usePlaintext().build();
    }
}
