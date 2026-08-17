package com.example.ordering.product.dto;

import com.example.ordering.category.domain.CatalogStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateProductStatusRequest(@NotNull CatalogStatus status) {
}
