package com.smartrestaurant.payment.service;

import com.smartrestaurant.payment.exception.InvalidAmountException;
import com.smartrestaurant.payment.exception.InvalidRequestException;
import com.smartrestaurant.payment.exception.TransactionNotFoundException;
import com.smartrestaurant.payment.generated.PaymentMethod;
import com.smartrestaurant.payment.generated.PaymentStatus;
import com.smartrestaurant.payment.generated.ProcessPaymentRequest;
import com.smartrestaurant.payment.model.Payment;
import com.smartrestaurant.payment.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the business rules of section 4.2. The repository is a Mockito mock (no database),
 * max amount = 500 and no artificial delay.
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(paymentRepository, new BigDecimal("500"), 0);
    }

    private static ProcessPaymentRequest request(long orderId, String customerId, String amount, String currency) {
        ProcessPaymentRequest request = new ProcessPaymentRequest();
        request.setOrderId(orderId);
        request.setCustomerId(customerId);
        request.setAmount(new BigDecimal(amount));
        request.setCurrency(currency);
        request.setMethod(PaymentMethod.CARD);
        return request;
    }

    /** New order: nothing stored yet, and save() returns what it receives. */
    private void givenNewOrder(long orderId) {
        when(paymentRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void validPayment_isApprovedAndStored() {
        givenNewOrder(42L);

        Payment payment = paymentService.processPayment(request(42L, "customer-1", "31.50", "TND"));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.getTransactionId()).startsWith("TX-");
        assertThat(payment.getMessage()).isEqualTo("Payment approved");
        assertThat(payment.getProcessedAt()).isNotNull();
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void amountEqualToTheMaximum_isStillApproved() {
        givenNewOrder(43L);

        Payment payment = paymentService.processPayment(request(43L, "customer-1", "500.00", "TND"));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void amountAboveTheMaximum_isRejectedAsANormalResponse() {
        givenNewOrder(44L);

        Payment payment = paymentService.processPayment(request(44L, "customer-1", "600.00", "TND"));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.getMessage()).contains("exceeds the maximum");
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void blockedCustomer_isRejected() {
        givenNewOrder(45L);

        Payment payment = paymentService.processPayment(request(45L, "BLOCKED", "20.00", "TND"));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.getMessage()).contains("blocked");
    }

    @Test
    void zeroAmount_raisesInvalidAmountFaultAndStoresNothing() {
        assertThatThrownBy(() -> paymentService.processPayment(request(46L, "customer-1", "0", "TND")))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessage("INVALID_AMOUNT: amount must be greater than 0");
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void blankCustomer_raisesInvalidRequestFault() {
        assertThatThrownBy(() -> paymentService.processPayment(request(47L, "  ", "10.00", "TND")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageStartingWith("INVALID_REQUEST:");
    }

    @Test
    void currencyNotThreeLetters_raisesInvalidRequestFault() {
        assertThatThrownBy(() -> paymentService.processPayment(request(48L, "customer-1", "10.00", "TN")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageStartingWith("INVALID_REQUEST:");
    }

    @Test
    void sameOrderTwice_returnsTheExistingTransactionWithoutChargingAgain() {
        Payment existing = new Payment();
        existing.setTransactionId("TX-already-there");
        existing.setOrderId(49L);
        existing.setStatus(PaymentStatus.APPROVED);
        existing.setProcessedAt(Instant.now());
        when(paymentRepository.findByOrderId(49L)).thenReturn(Optional.of(existing));

        Payment payment = paymentService.processPayment(request(49L, "customer-1", "31.50", "TND"));

        assertThat(payment.getTransactionId()).isEqualTo("TX-already-there");
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void verifyUnknownTransaction_raisesTransactionNotFoundFault() {
        when(paymentRepository.findByTransactionId("TX-unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.verifyPayment("TX-unknown"))
                .isInstanceOf(TransactionNotFoundException.class)
                .hasMessageStartingWith("TRANSACTION_NOT_FOUND:");
    }
}
