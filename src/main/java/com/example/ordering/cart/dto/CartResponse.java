package com.example.ordering.cart.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CartResponse(
    UUID cartId,
    List<CartItemResponse> items,
    int itemCount,
    BigDecimal subtotal,
    String currency,
    OffsetDateTime updatedAt
) {
}
