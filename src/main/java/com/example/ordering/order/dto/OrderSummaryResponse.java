package com.example.ordering.order.dto;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record OrderSummaryResponse(
    String orderNumber,
    BigDecimal totalAmount,
    String currency,
    OrderStatus orderStatus,
    PaymentStatus paymentStatus,
    OffsetDateTime createdAt
) {
}
