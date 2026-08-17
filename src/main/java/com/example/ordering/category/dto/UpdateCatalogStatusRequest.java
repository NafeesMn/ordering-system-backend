package com.example.ordering.category.dto;

import com.example.ordering.category.domain.CatalogStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateCatalogStatusRequest(@NotNull CatalogStatus status) {
}
