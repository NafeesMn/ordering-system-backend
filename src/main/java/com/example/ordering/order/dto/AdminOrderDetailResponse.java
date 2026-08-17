package com.example.ordering.order.dto;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record AdminOrderDetailResponse(
    String orderNumber,
    UUID customerId,
    String customerName,
    String customerEmail,
    List<OrderItemResponse> items,
    BigDecimal subtotal,
    BigDecimal tax,
    BigDecimal deliveryFee,
    BigDecimal totalAmount,
    String currency,
    OrderStatus orderStatus,
    PaymentStatus paymentStatus,
    List<OrderStatusHistoryResponse> history,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    OrderStatus nextStatus
) {
}
