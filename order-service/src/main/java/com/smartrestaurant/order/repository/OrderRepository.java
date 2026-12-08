package com.smartrestaurant.order.repository;

import com.smartrestaurant.order.model.CustomerOrder;
import com.smartrestaurant.order.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    /** Used by the pending payment retry: orders still in a given status, created before a given time. */
    List<CustomerOrder> findByStatusAndCreatedAtBeforeOrderByIdAsc(OrderStatus status, Instant createdBefore);
}
