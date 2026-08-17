package com.example.ordering.cart.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record AddCartItemRequest(
    @NotNull(message = "Product is required") UUID productId,
    @Positive(message = "Quantity must be greater than zero")
    @Max(value = 99, message = "Quantity cannot exceed 99") int quantity
) {
}
