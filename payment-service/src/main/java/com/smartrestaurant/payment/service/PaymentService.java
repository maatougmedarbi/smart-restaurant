package com.smartrestaurant.payment.service;

import com.smartrestaurant.payment.exception.InvalidAmountException;
import com.smartrestaurant.payment.exception.InvalidRequestException;
import com.smartrestaurant.payment.exception.TransactionNotFoundException;
import com.smartrestaurant.payment.generated.PaymentStatus;
import com.smartrestaurant.payment.generated.ProcessPaymentRequest;
import com.smartrestaurant.payment.model.Payment;
import com.smartrestaurant.payment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Business rules of the simulated payment provider (contract section 4.2).
 * The SOAP endpoint only translates XML to calls on this class.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    static final String BLOCKED_CUSTOMER = "BLOCKED";

    private final PaymentRepository paymentRepository;
    private final BigDecimal maxAmount;
    private final long simulatedDelayMs;

    public PaymentService(PaymentRepository paymentRepository,
                          @Value("${payment.max-amount}") BigDecimal maxAmount,
                          @Value("${payment.simulated-delay-ms}") long simulatedDelayMs) {
        this.paymentRepository = paymentRepository;
        this.maxAmount = maxAmount;
        this.simulatedDelayMs = simulatedDelayMs;
    }

    /**
     * ProcessPayment:
     * 1. invalid input -> SOAP Fault (INVALID_AMOUNT / INVALID_REQUEST)
     * 2. optional artificial delay (PAYMENT_SIMULATED_DELAY_MS)
     * 3. idempotency: same orderId already processed -> return the stored transaction, never charge twice
     * 4. otherwise decide APPROVED / REJECTED (REJECTED is a normal answer, not a fault) and store it
     */
    public Payment processPayment(ProcessPaymentRequest request) {
        validate(request);
        simulateProviderDelay();

        Optional<Payment> existing = paymentRepository.findByOrderId(request.getOrderId());
        if (existing.isPresent()) {
            log.info("Idempotent replay for orderId={}: returning existing transaction {}",
                    request.getOrderId(), existing.get().getTransactionId());
            return existing.get();
        }

        Payment payment = decide(request);
        try {
            Payment saved = paymentRepository.save(payment);
            log.info("Payment {} for orderId={} amount={} {} -> {}", saved.getTransactionId(), saved.getOrderId(),
                    saved.getAmount(), saved.getCurrency(), saved.getStatus());
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // Two retries of the same order arrived at the same time: the unique orderId column
            // rejected the second insert. We return the transaction that won, still without charging twice.
            log.warn("Concurrent payment for orderId={}, returning the stored transaction", request.getOrderId());
            return paymentRepository.findByOrderId(request.getOrderId()).orElseThrow(() -> ex);
        }
    }

    /** VerifyPayment: the stored transaction, or a TRANSACTION_NOT_FOUND fault. */
    public Payment verifyPayment(String transactionId) {
        return paymentRepository.findByTransactionId(transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));
    }

    private void validate(ProcessPaymentRequest request) {
        if (request.getAmount() == null || request.getAmount().signum() <= 0) {
            throw new InvalidAmountException("amount must be greater than 0");
        }
        if (request.getCustomerId() == null || request.getCustomerId().isBlank()) {
            throw new InvalidRequestException("customerId must not be blank");
        }
        if (request.getCurrency() == null || !request.getCurrency().matches("[A-Za-z]{3}")) {
            throw new InvalidRequestException("currency must be a 3-letter code, for example TND");
        }
    }

    private Payment decide(ProcessPaymentRequest request) {
        String currency = request.getCurrency().toUpperCase(Locale.ROOT);
        boolean blocked = BLOCKED_CUSTOMER.equals(request.getCustomerId());
        boolean aboveMax = request.getAmount().compareTo(maxAmount) > 0;

        Payment payment = new Payment();
        payment.setTransactionId("TX-" + UUID.randomUUID());
        payment.setOrderId(request.getOrderId());
        payment.setCustomerId(request.getCustomerId());
        payment.setAmount(request.getAmount());
        payment.setCurrency(currency);
        payment.setMethod(request.getMethod());
        payment.setProcessedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));

        if (blocked) {
            payment.setStatus(PaymentStatus.REJECTED);
            payment.setMessage("Payment rejected: customer is blocked");
        } else if (aboveMax) {
            payment.setStatus(PaymentStatus.REJECTED);
            payment.setMessage("Payment rejected: amount exceeds the maximum of " + maxAmount + " " + currency);
        } else {
            payment.setStatus(PaymentStatus.APPROVED);
            payment.setMessage("Payment approved");
        }
        return payment;
    }

    /** Simulates a slow external provider, so the Order Service can demo its timeout live. */
    private void simulateProviderDelay() {
        if (simulatedDelayMs <= 0) {
            return;
        }
        log.info("Simulating a slow provider: sleeping {} ms", simulatedDelayMs);
        try {
            Thread.sleep(simulatedDelayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
