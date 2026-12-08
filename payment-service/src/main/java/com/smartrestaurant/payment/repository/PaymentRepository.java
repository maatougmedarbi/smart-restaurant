package com.smartrestaurant.payment.repository;

import com.smartrestaurant.payment.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Data access for payments. Spring Data generates the queries from the method names.
 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** Used for idempotency: has this order already been paid (or rejected)? */
    Optional<Payment> findByOrderId(Long orderId);

    /** Used by VerifyPayment. */
    Optional<Payment> findByTransactionId(String transactionId);
}
