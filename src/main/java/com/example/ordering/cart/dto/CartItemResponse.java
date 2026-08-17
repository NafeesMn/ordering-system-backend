package com.example.ordering.cart.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
    UUID itemId,
    UUID productId,
    String productName,
    String imageUrl,
    BigDecimal unitPrice,
    int quantity,
    BigDecimal subtotal,
    int availableQuantity,
    boolean available
) {
}
