package com.example.ordering.order.dto;

import com.example.ordering.order.domain.OrderStatus;
import java.time.OffsetDateTime;

public record OrderStatusHistoryResponse(
    OrderStatus previousStatus,
    OrderStatus newStatus,
    String changedBy,
    OffsetDateTime createdAt
) {
}
