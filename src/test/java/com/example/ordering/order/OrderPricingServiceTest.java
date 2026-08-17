package com.example.ordering.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ordering.order.service.OrderPricingService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class OrderPricingServiceTest {

    private final OrderPricingService pricingService = new OrderPricingService();

    @Test
    void calculatesAuthoritativeMoneyWithHalfUpRounding() {
        OrderPricingService.OrderTotals totals = pricingService.calculate(new BigDecimal("25.01"));

        assertThat(totals.subtotal()).isEqualByComparingTo("25.01");
        assertThat(totals.tax()).isEqualByComparingTo("1.50");
        assertThat(totals.deliveryFee()).isEqualByComparingTo("5.00");
        assertThat(totals.totalAmount()).isEqualByComparingTo("31.51");
    }
}
