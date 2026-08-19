package com.example.ordering.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.ordering.common.exception.InvalidOrderStateException;
import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CustomerOrderTest {

    @Test
    void paidFulfillmentAdvancesThroughTheOnlyAllowedChain() {
        CustomerOrder order = order();
        order.beginPayment();
        order.confirmPayment();

        assertThat(order.nextFulfillmentStatus()).isEqualTo(OrderStatus.PREPARING);
        assertThat(order.advanceTo(OrderStatus.PREPARING)).isEqualTo(OrderStatus.PAYMENT_CONFIRMED);
        assertThat(order.advanceTo(OrderStatus.READY)).isEqualTo(OrderStatus.PREPARING);
        assertThat(order.advanceTo(OrderStatus.COMPLETED)).isEqualTo(OrderStatus.READY);
        assertThat(order.nextFulfillmentStatus()).isNull();
    }

    @Test
    void unpaidOrdersAndSkippedOrRepeatedStatesAreRejectedWithoutMutation() {
        CustomerOrder unpaid = order();
        assertThatThrownBy(() -> unpaid.advanceTo(OrderStatus.PREPARING))
            .isInstanceOf(InvalidOrderStateException.class);
        assertThat(unpaid.getOrderStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        CustomerOrder paid = order();
        paid.beginPayment();
        paid.confirmPayment();
        assertThatThrownBy(() -> paid.advanceTo(OrderStatus.READY))
            .isInstanceOf(InvalidOrderStateException.class)
            .hasMessageContaining("PREPARING");
        assertThat(paid.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_CONFIRMED);
    }

    @Test
    void providerCancellationKeepsOrderAndPaymentStatesDistinctAndTerminal() {
        CustomerOrder order = order();
        order.beginPayment();

        assertThat(order.cancelPayment()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThatThrownBy(order::cancelPayment).isInstanceOf(InvalidPaymentStateException.class);
    }

    private CustomerOrder order() {
        return new CustomerOrder(
            "ORD-STATE-TEST", null, new BigDecimal("12.50"), new BigDecimal("0.75"),
            new BigDecimal("5.00"), new BigDecimal("18.25"), "MYR"
        );
    }
}
