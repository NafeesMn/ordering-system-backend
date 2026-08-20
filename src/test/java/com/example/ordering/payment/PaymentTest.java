package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.gateway.PaymentSession;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PaymentTest {

    @Test
    void snapshotsOrderMoneyAndAllowsOnlyPendingToProcessingToSuccess() {
        CustomerOrder order = order();
        Payment payment = new Payment(order, "bayarcash");

        assertThat(payment.getAmount()).isEqualByComparingTo("18.25");
        assertThat(payment.getCurrency()).isEqualTo("MYR");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);

        payment.activate(new PaymentSession("txn_123", "https://checkout.test/result"));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        payment.succeed();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);

        assertThatThrownBy(payment::succeed)
            .isInstanceOf(InvalidPaymentStateException.class)
            .hasMessageContaining("processing");
    }

    @Test
    void failureIsTerminalAndSessionMustBeComplete() {
        Payment payment = new Payment(order(), "bayarcash");

        assertThatThrownBy(() -> payment.activate(new PaymentSession("", "")))
            .isInstanceOf(IllegalArgumentException.class);
        payment.fail();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        payment.activate(new PaymentSession("pi_late", "https://checkout.test/payment-intent/pi_late"));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getProviderTransactionId()).isEqualTo("pi_late");
        assertThatThrownBy(() -> payment.activate(new PaymentSession("pi_other", "https://example.test")))
            .isInstanceOf(InvalidPaymentStateException.class)
            .hasMessageContaining("different provider session");
    }

    @Test
    void providerCancellationIsASeparateTerminalState() {
        Payment payment = new Payment(order(), "bayarcash");

        payment.cancel();

        payment.activate(new PaymentSession(
            "pi_after_callback", "https://checkout.test/payment-intent/pi_after_callback"
        ));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(payment.getProviderTransactionId()).isEqualTo("pi_after_callback");
        assertThatThrownBy(payment::succeed).isInstanceOf(InvalidPaymentStateException.class);
    }

    private CustomerOrder order() {
        return new CustomerOrder(
            "ORD-20260817-PAYTEST1",
            null,
            new BigDecimal("12.50"),
            new BigDecimal("0.75"),
            new BigDecimal("5.00"),
            new BigDecimal("18.25"),
            "MYR"
        );
    }
}
