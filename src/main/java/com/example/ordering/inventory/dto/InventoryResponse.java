package com.example.ordering.inventory.dto;

import com.example.ordering.category.domain.CatalogStatus;
import java.time.OffsetDateTime;
import java.util.UUID;

public record InventoryResponse(
    UUID productId,
    String productName,
    UUID categoryId,
    String categoryName,
    CatalogStatus productStatus,
    int quantity,
    long version,
    OffsetDateTime updatedAt
) {
}
