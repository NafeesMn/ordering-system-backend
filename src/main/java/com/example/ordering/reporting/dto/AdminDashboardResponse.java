package com.example.ordering.reporting.dto;

import com.example.ordering.order.dto.AdminOrderSummaryResponse;
import java.math.BigDecimal;
import java.util.List;

public record AdminDashboardResponse(
    long totalOrders,
    long completedOrders,
    long pendingOrders,
    BigDecimal revenue,
    String currency,
    List<AdminOrderSummaryResponse> recentOrders,
    List<TopSellingProductResponse> topSellingProducts
) {
}
