package com.example.ordering.order.dto;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record OrderDetailResponse(
    String orderNumber,
    List<OrderItemResponse> items,
    BigDecimal subtotal,
    BigDecimal tax,
    BigDecimal deliveryFee,
    BigDecimal totalAmount,
    String currency,
    OrderStatus orderStatus,
    PaymentStatus paymentStatus,
    List<OrderStatusHistoryResponse> statusHistory,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    boolean cancellable
) {
}
