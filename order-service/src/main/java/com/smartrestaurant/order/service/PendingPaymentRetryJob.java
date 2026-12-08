package com.smartrestaurant.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Background task that gives a second chance to the orders kept PENDING by the payment fallback:
 * once the Payment Service is back, they become CONFIRMED (or PAYMENT_FAILED) without any client action,
 * and the WatchOrder streams receive the new status.
 * Can be turned off with order.pending-retry.enabled=false (it is off in the tests).
 */
@Component
@ConditionalOnProperty(prefix = "order.pending-retry", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PendingPaymentRetryJob {

    private static final Logger log = LoggerFactory.getLogger(PendingPaymentRetryJob.class);

    private final OrderService orderService;
    private final long minAgeMs;

    public PendingPaymentRetryJob(OrderService orderService,
                                  @Value("${order.pending-retry.min-age-ms}") long minAgeMs) {
        this.orderService = orderService;
        this.minAgeMs = minAgeMs;
    }

    /** fixedDelay: the next round starts only when this one is finished, so two rounds never overlap. */
    @Scheduled(fixedDelayString = "${order.pending-retry.interval-ms}",
            initialDelayString = "${order.pending-retry.interval-ms}")
    public void retryPendingPayments() {
        try {
            // orders younger than min-age may still be in the middle of CreateOrder: leave them alone
            int changed = orderService.retryPendingPayments(Instant.now().minusMillis(minAgeMs));
            if (changed > 0) {
                log.info("Pending payment retry: {} order(s) updated", changed);
            }
        } catch (RuntimeException e) {
            log.warn("Pending payment retry failed, will try again at the next round", e);
        }
    }
}
