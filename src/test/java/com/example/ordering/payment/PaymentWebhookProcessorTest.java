package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.common.metrics.BusinessMetrics;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.order.service.OrderInventoryAllocationService;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.domain.PaymentTransaction;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import com.example.ordering.payment.gateway.WebhookOutcome;
import com.example.ordering.payment.repository.PaymentRepository;
import com.example.ordering.payment.repository.PaymentTransactionRepository;
import com.example.ordering.payment.webhook.PaymentWebhookProcessor;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookProcessorTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentTransactionRepository transactionRepository;

    @Mock
    private OrderStatusHistoryRepository historyRepository;

    @Mock
    private OrderInventoryAllocationService inventoryAllocationService;

    @Mock
    private BusinessMetrics businessMetrics;

    private PaymentWebhookProcessor processor;
    private Payment payment;
    private CustomerOrder order;

    @BeforeEach
    void setUp() {
        processor = new PaymentWebhookProcessor(
            paymentRepository,
            transactionRepository,
            historyRepository,
            inventoryAllocationService,
            businessMetrics
        );
        payment = mock(Payment.class);
        order = mock(CustomerOrder.class);
        lenient().when(payment.getId()).thenReturn(42L);
        lenient().when(payment.getPublicId())
            .thenReturn(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"));
        when(payment.getAmount()).thenReturn(new BigDecimal("18.25"));
        when(payment.getCurrency()).thenReturn("MYR");
        when(payment.getOrder()).thenReturn(order);
        when(order.getOrderNumber()).thenReturn("ORD-20260819-ABC123");
        lenient().when(order.getOrderStatus()).thenReturn(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void resolvesBayarcashTransactionThroughSignedOrderAndAppliesCancellation() {
        when(paymentRepository.findByProviderTransactionForUpdate("bayarcash", "trx_abc123"))
            .thenReturn(Optional.empty());
        when(paymentRepository.findByProviderOrderNumberForUpdate(
            "bayarcash", "ORD-20260819-ABC123"
        )).thenReturn(Optional.of(payment));
        when(transactionRepository.findByProviderEventId("bayarcash:trx_abc123:4"))
            .thenReturn(Optional.empty());
        when(order.cancelPayment()).thenReturn(OrderStatus.PENDING_PAYMENT);

        var response = processor.process("bayarcash", webhook(WebhookOutcome.CANCELLED, "4"));

        assertThat(response.duplicate()).isFalse();
        verify(payment).cancel();
        verify(order).cancelPayment();
        verify(inventoryAllocationService).restore(order);
        verify(businessMetrics).paymentFailed();
        verify(historyRepository).save(any());
        verify(transactionRepository).saveAndFlush(any(PaymentTransaction.class));
    }

    @Test
    void laterFailureCannotRegressSuccessfulPayment() {
        when(payment.getStatus()).thenReturn(PaymentStatus.SUCCESS);
        when(paymentRepository.findByProviderTransactionForUpdate("bayarcash", "trx_abc123"))
            .thenReturn(Optional.empty());
        when(paymentRepository.findByProviderOrderNumberForUpdate(
            "bayarcash", "ORD-20260819-ABC123"
        )).thenReturn(Optional.of(payment));
        when(transactionRepository.findByProviderEventId("bayarcash:trx_abc123:2"))
            .thenReturn(Optional.empty());

        var response = processor.process("bayarcash", webhook(WebhookOutcome.FAILED, "2"));

        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(payment, never()).fail();
        verify(order, never()).failPayment();
        verify(inventoryAllocationService, never()).restore(any());
        verify(transactionRepository).saveAndFlush(any(PaymentTransaction.class));
    }

    @Test
    void rejectsSignedOrderReferenceThatDoesNotMatchTransactionPayment() {
        when(paymentRepository.findByProviderTransactionForUpdate("bayarcash", "trx_abc123"))
            .thenReturn(Optional.of(payment));
        when(transactionRepository.findByProviderEventId("bayarcash:trx_abc123:3"))
            .thenReturn(Optional.empty());
        VerifiedWebhook mismatch = new VerifiedWebhook(
            "bayarcash:trx_abc123:3",
            "trx_abc123",
            "ORD-DIFFERENT",
            "bayarcash.transaction.success",
            WebhookOutcome.SUCCESS,
            new BigDecimal("18.25"),
            "MYR",
            "{}"
        );

        assertThatThrownBy(() -> processor.process("bayarcash", mismatch))
            .isInstanceOfSatisfying(InvalidPaymentStateException.class, exception ->
                assertThat(exception.getCode()).isEqualTo("PAYMENT_ORDER_MISMATCH")
            );
        verify(payment, never()).succeed();
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    private VerifiedWebhook webhook(WebhookOutcome outcome, String status) {
        return new VerifiedWebhook(
            "bayarcash:trx_abc123:" + status,
            "trx_abc123",
            "ORD-20260819-ABC123",
            "bayarcash.transaction.test",
            outcome,
            new BigDecimal("18.25"),
            "MYR",
            "{\"transaction_id\":\"trx_abc123\"}"
        );
    }
}
