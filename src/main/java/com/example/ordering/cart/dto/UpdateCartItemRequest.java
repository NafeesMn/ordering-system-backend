package com.example.ordering.cart.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;

public record UpdateCartItemRequest(
    @Positive(message = "Quantity must be greater than zero")
    @Max(value = 99, message = "Quantity cannot exceed 99") int quantity
) {
}
