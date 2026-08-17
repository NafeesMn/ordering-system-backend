package com.example.ordering.order.repository;

import java.math.BigDecimal;
import java.util.UUID;

public interface TopSellingProductView {
    UUID getProductId();
    String getProductName();
    Long getQuantitySold();
    BigDecimal getRevenue();
}
