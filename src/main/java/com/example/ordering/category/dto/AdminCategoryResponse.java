package com.example.ordering.category.dto;

import com.example.ordering.category.domain.CatalogStatus;
import java.util.UUID;

public record AdminCategoryResponse(
    UUID categoryId,
    String name,
    String description,
    CatalogStatus status
) {
}
