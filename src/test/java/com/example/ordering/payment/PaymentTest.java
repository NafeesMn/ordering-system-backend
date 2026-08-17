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
        Payment payment = new Payment(order, "sandbox");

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
        Payment payment = new Payment(order(), "sandbox");

        assertThatThrownBy(() -> payment.activate(new PaymentSession("", "")))
            .isInstanceOf(IllegalArgumentException.class);
        payment.fail();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThatThrownBy(() -> payment.activate(new PaymentSession("txn", "https://example.test")))
            .isInstanceOf(InvalidPaymentStateException.class);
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
