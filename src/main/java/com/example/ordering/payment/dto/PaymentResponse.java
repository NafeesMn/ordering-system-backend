package com.example.ordering.payment.dto;

import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PaymentResponse(
    UUID paymentId,
    String orderNumber,
    String provider,
    String providerTransactionId,
    BigDecimal amount,
    String currency,
    PaymentStatus status,
    String paymentUrl,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
}
