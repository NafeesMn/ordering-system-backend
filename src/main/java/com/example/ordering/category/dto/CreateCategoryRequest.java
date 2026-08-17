package com.example.ordering.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(
    @NotBlank @Size(max = 120) String name,
    @Size(max = 1000) String description
) {
}
