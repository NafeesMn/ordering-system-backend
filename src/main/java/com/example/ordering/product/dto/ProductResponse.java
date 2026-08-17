package com.example.ordering.product.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductResponse(
    UUID publicId,
    UUID categoryId,
    String categoryName,
    String name,
    String description,
    BigDecimal price,
    String currency,
    String imageUrl,
    int availableQuantity,
    boolean inStock
) {
}
