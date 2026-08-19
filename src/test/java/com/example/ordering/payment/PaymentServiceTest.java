package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentGatewayRegistry;
import com.example.ordering.payment.gateway.PaymentRequest;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.service.PaymentLifecycleService;
import com.example.ordering.payment.service.PaymentService;
import com.example.ordering.user.domain.User;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentGatewayRegistry gatewayRegistry;

    @Mock
    private PaymentLifecycleService lifecycleService;

    @Mock
    private PaymentGateway gateway;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(gatewayRegistry, lifecycleService);
        when(gatewayRegistry.defaultGateway()).thenReturn(gateway);
        when(gateway.provider()).thenReturn("sandbox");
    }

    @Test
    void activatesThePersistedPaymentAfterGatewaySessionCreation() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Payment payment = payment(paymentId);
        PaymentSession session = new PaymentSession("txn_123", "https://checkout.test/session");
        PaymentResponse expected = mock(PaymentResponse.class);
        when(lifecycleService.begin(userId, "ORD-1", "sandbox")).thenReturn(payment);
        when(gateway.createPayment(any(PaymentRequest.class))).thenReturn(session);
        when(lifecycleService.activate(paymentId, session)).thenReturn(expected);

        assertThat(paymentService.initiate(userId, "ORD-1")).isSameAs(expected);
        verify(lifecycleService).activate(paymentId, session);
        ArgumentCaptor<PaymentRequest> requestCaptor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(gateway).createPayment(requestCaptor.capture());
        assertThat(requestCaptor.getValue().payerName()).isEqualTo("Payment Customer");
        assertThat(requestCaptor.getValue().payerEmail()).isEqualTo("customer@example.com");
    }

    @Test
    void marksThePersistedPaymentFailedWhenTheGatewayCannotCreateASession() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Payment payment = payment(paymentId);
        PaymentGatewayException failure = new PaymentGatewayException(
            "PAYMENT_GATEWAY_ERROR", "Provider unavailable"
        );
        when(lifecycleService.begin(userId, "ORD-2", "sandbox")).thenReturn(payment);
        when(gateway.createPayment(any(PaymentRequest.class))).thenThrow(failure);

        assertThatThrownBy(() -> paymentService.initiate(userId, "ORD-2")).isSameAs(failure);
        verify(lifecycleService).failInitiation(paymentId, "sandbox");
        verify(lifecycleService, never()).activate(any(), any());
    }

    @Test
    void preservesPendingPaymentWhenGatewayResultIsAmbiguous() {
        UUID userId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Payment payment = payment(paymentId);
        PaymentGatewayException failure = new PaymentGatewayException(
            "PAYMENT_GATEWAY_RESULT_UNKNOWN", "Provider result unknown"
        );
        when(lifecycleService.begin(userId, "ORD-3", "sandbox")).thenReturn(payment);
        when(gateway.createPayment(any(PaymentRequest.class))).thenThrow(failure);

        assertThatThrownBy(() -> paymentService.initiate(userId, "ORD-3")).isSameAs(failure);
        verify(lifecycleService, never()).failInitiation(any(), any());
        verify(lifecycleService, never()).activate(any(), any());
    }

    private Payment payment(UUID paymentId) {
        Payment payment = mock(Payment.class);
        when(payment.getPublicId()).thenReturn(paymentId);
        when(payment.getAmount()).thenReturn(new BigDecimal("18.25"));
        when(payment.getCurrency()).thenReturn("MYR");
        CustomerOrder order = mock(CustomerOrder.class);
        User user = mock(User.class);
        when(payment.getOrder()).thenReturn(order);
        when(order.getUser()).thenReturn(user);
        when(user.getName()).thenReturn("Payment Customer");
        when(user.getEmail()).thenReturn("customer@example.com");
        return payment;
    }
}
