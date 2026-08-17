package com.example.ordering.order.dto;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AdminOrderSummaryResponse(
    String orderNumber,
    UUID customerId,
    String customerName,
    String customerEmail,
    BigDecimal totalAmount,
    String currency,
    OrderStatus orderStatus,
    PaymentStatus paymentStatus,
    OffsetDateTime createdAt
) {
}
