package com.example.ordering.payment.gateway;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentRequest(
    UUID paymentId,
    String orderNumber,
    BigDecimal amount,
    String currency,
    String payerName,
    String payerEmail
) {
}
