package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.order.service.OrderInventoryAllocationService;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.repository.PaymentRepository;
import com.example.ordering.payment.service.PaymentLifecycleService;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentLifecycleServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStatusHistoryRepository historyRepository;

    @Mock
    private OrderInventoryAllocationService inventoryAllocationService;

    private PaymentLifecycleService lifecycleService;

    @BeforeEach
    void setUp() {
        lifecycleService = new PaymentLifecycleService(
            paymentRepository,
            orderRepository,
            historyRepository,
            inventoryAllocationService
        );
    }

    @Test
    void attachesLateProviderSessionWithoutRegressingSuccessfulCallback() {
        UUID paymentId = UUID.randomUUID();
        CustomerOrder order = order();
        order.beginPayment();
        Payment payment = new Payment(order, "bayarcash");
        payment.succeed();
        order.confirmPayment();
        PaymentSession session = new PaymentSession(
            "pi_late_response",
            "https://console.bayarcash-sandbox.com/payment-intent/pi_late_response"
        );
        when(paymentRepository.findByPublicIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        var response = lifecycleService.activate(paymentId, session);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("pi_late_response");
        assertThat(response.paymentUrl()).isNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(paymentRepository).saveAndFlush(payment);
    }

    private CustomerOrder order() {
        return new CustomerOrder(
            "ORD-RACE-TEST",
            null,
            new BigDecimal("12.50"),
            new BigDecimal("0.75"),
            new BigDecimal("5.00"),
            new BigDecimal("18.25"),
            "MYR"
        );
    }
}
