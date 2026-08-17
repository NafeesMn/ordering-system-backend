package com.example.ordering.reporting.service;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.order.repository.OrderItemRepository;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.service.AdminOrderService;
import com.example.ordering.payment.repository.PaymentRepository;
import com.example.ordering.reporting.dto.AdminDashboardResponse;
import com.example.ordering.reporting.dto.TopSellingProductResponse;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminDashboardService {

    private static final String CURRENCY = "MYR";
    private static final List<OrderStatus> PENDING_STATUSES = List.of(
        OrderStatus.PENDING_PAYMENT,
        OrderStatus.PAYMENT_CONFIRMED,
        OrderStatus.PREPARING,
        OrderStatus.READY
    );

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final AdminOrderService adminOrderService;

    public AdminDashboardService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        PaymentRepository paymentRepository,
        AdminOrderService adminOrderService
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.paymentRepository = paymentRepository;
        this.adminOrderService = adminOrderService;
    }

    @Transactional(readOnly = true)
    public AdminDashboardResponse getDashboard() {
        return new AdminDashboardResponse(
            orderRepository.count(),
            orderRepository.countByOrderStatus(OrderStatus.COMPLETED),
            orderRepository.countByOrderStatusIn(PENDING_STATUSES),
            paymentRepository.sumAmountByStatus(PaymentStatus.SUCCESS),
            CURRENCY,
            orderRepository.findRecent(PageRequest.of(0, 5)).stream()
                .map(adminOrderService::toSummary)
                .toList(),
            orderItemRepository.findTopSelling(PaymentStatus.SUCCESS, PageRequest.of(0, 5)).stream()
                .map(product -> new TopSellingProductResponse(
                    product.getProductId(), product.getProductName(), product.getQuantitySold(),
                    product.getRevenue(), CURRENCY
                ))
                .toList()
        );
    }
}
