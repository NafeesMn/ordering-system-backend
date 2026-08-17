package com.example.ordering.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;

@Service
public class OrderPricingService {

    static final BigDecimal TAX_RATE = new BigDecimal("0.06");
    static final BigDecimal DELIVERY_FEE = new BigDecimal("5.00");

    public OrderTotals calculate(BigDecimal rawSubtotal) {
        BigDecimal subtotal = money(rawSubtotal);
        BigDecimal tax = money(subtotal.multiply(TAX_RATE));
        BigDecimal deliveryFee = DELIVERY_FEE;
        return new OrderTotals(subtotal, tax, deliveryFee, subtotal.add(tax).add(deliveryFee));
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public record OrderTotals(
        BigDecimal subtotal,
        BigDecimal tax,
        BigDecimal deliveryFee,
        BigDecimal totalAmount
    ) {
    }
}
