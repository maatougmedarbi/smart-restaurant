package com.smartrestaurant.bff;

import com.smartrestaurant.bff.error.GrpcStatusMapping;
import io.grpc.Status;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit test of the gRPC -> HTTP translation (no Spring, no network). */
class MappingTest {

    @Test
    void grpcCodes_areMappedToTheClosestHttpStatus() {
        assertEquals(HttpStatus.BAD_REQUEST, GrpcStatusMapping.toHttpStatus(Status.Code.INVALID_ARGUMENT));
        assertEquals(HttpStatus.NOT_FOUND, GrpcStatusMapping.toHttpStatus(Status.Code.NOT_FOUND));
        assertEquals(HttpStatus.CONFLICT, GrpcStatusMapping.toHttpStatus(Status.Code.FAILED_PRECONDITION));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, GrpcStatusMapping.toHttpStatus(Status.Code.UNAVAILABLE));
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, GrpcStatusMapping.toHttpStatus(Status.Code.DEADLINE_EXCEEDED));
        assertEquals(HttpStatus.BAD_GATEWAY, GrpcStatusMapping.toHttpStatus(Status.Code.INTERNAL));
        assertEquals(HttpStatus.BAD_GATEWAY, GrpcStatusMapping.toHttpStatus(Status.Code.UNKNOWN));
    }
}
