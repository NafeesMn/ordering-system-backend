package com.example.ordering.reporting.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record TopSellingProductResponse(
    UUID productId,
    String productName,
    long quantitySold,
    BigDecimal revenue,
    String currency
) {
}
