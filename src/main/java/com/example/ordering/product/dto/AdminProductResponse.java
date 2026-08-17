package com.example.ordering.product.dto;

import com.example.ordering.category.domain.CatalogStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AdminProductResponse(
    UUID productId,
    UUID categoryId,
    String categoryName,
    String name,
    String description,
    BigDecimal price,
    String currency,
    String imageUrl,
    CatalogStatus status,
    int quantity,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
}
