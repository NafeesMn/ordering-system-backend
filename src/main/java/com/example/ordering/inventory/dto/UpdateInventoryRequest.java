package com.example.ordering.inventory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record UpdateInventoryRequest(
    @NotNull(message = "Quantity is required")
    @PositiveOrZero(message = "Quantity cannot be negative") Integer quantity,
    @NotNull(message = "Inventory version is required")
    @PositiveOrZero(message = "Inventory version cannot be negative") Long version
) {
}
