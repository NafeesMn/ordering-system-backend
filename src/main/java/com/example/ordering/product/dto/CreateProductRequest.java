package com.example.ordering.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateProductRequest(
    @NotNull UUID categoryId,
    @NotBlank @Size(max = 180) String name,
    @Size(max = 2000) String description,
    @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal price,
    @Size(max = 1000) String imageUrl,
    @PositiveOrZero int initialQuantity
) {
}
