package com.example.ordering.order.service;

import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderItem;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.OrderStatusHistory;
import com.example.ordering.order.dto.AdminOrderDetailResponse;
import com.example.ordering.order.dto.AdminOrderSummaryResponse;
import com.example.ordering.order.dto.OrderItemResponse;
import com.example.ordering.order.dto.OrderStatusHistoryResponse;
import com.example.ordering.order.repository.OrderItemRepository;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminOrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final UserRepository userRepository;

    public AdminOrderService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        UserRepository userRepository
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminOrderSummaryResponse> find(
        int page,
        int size,
        String search,
        OrderStatus status
    ) {
        Page<CustomerOrder> orders = orderRepository.findAdminOrders(
            search == null ? "" : search.trim(), status,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        return PageResponse.from(orders.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public AdminOrderDetailResponse find(String orderNumber) {
        return toDetail(requireOrder(orderNumber));
    }

    @Transactional
    public AdminOrderDetailResponse updateStatus(UUID adminPublicId, String orderNumber, OrderStatus target) {
        User admin = userRepository.findByPublicId(adminPublicId).orElseThrow(() -> new ResourceNotFoundException(
            "USER_NOT_FOUND", "Administrator was not found"
        ));
        CustomerOrder order = orderRepository.findAdminForUpdate(orderNumber)
            .orElseThrow(() -> orderNotFound(orderNumber));
        OrderStatus previous = order.advanceTo(target);
        orderRepository.save(order);
        historyRepository.saveAndFlush(new OrderStatusHistory(order, previous, target, admin));
        return toDetail(order);
    }

    public AdminOrderSummaryResponse toSummary(CustomerOrder order) {
        User customer = order.getUser();
        return new AdminOrderSummaryResponse(
            order.getOrderNumber(), customer.getPublicId(), customer.getName(), customer.getEmail(),
            order.getTotalAmount(), order.getCurrency(), order.getOrderStatus(),
            order.getPaymentStatus(), order.getCreatedAt()
        );
    }

    private AdminOrderDetailResponse toDetail(CustomerOrder order) {
        List<OrderItem> items = orderItemRepository.findDetailedByOrderId(order.getId());
        List<OrderStatusHistory> history = historyRepository.findDetailedByOrderId(order.getId());
        User customer = order.getUser();
        return new AdminOrderDetailResponse(
            order.getOrderNumber(), customer.getPublicId(), customer.getName(), customer.getEmail(),
            items.stream().map(item -> new OrderItemResponse(
                item.getProduct().getPublicId(), item.getProductName(), item.getUnitPrice(),
                item.getQuantity(), item.getSubtotal()
            )).toList(),
            order.getSubtotal(), order.getTax(), order.getDeliveryFee(), order.getTotalAmount(),
            order.getCurrency(), order.getOrderStatus(), order.getPaymentStatus(),
            history.stream().map(entry -> new OrderStatusHistoryResponse(
                entry.getPreviousStatus(), entry.getNewStatus(), entry.getChangedBy(), entry.getCreatedAt()
            )).toList(),
            order.getCreatedAt(), order.getUpdatedAt(), order.nextFulfillmentStatus()
        );
    }

    private CustomerOrder requireOrder(String orderNumber) {
        return orderRepository.findAdminByOrderNumber(orderNumber)
            .orElseThrow(() -> orderNotFound(orderNumber));
    }

    private ResourceNotFoundException orderNotFound(String orderNumber) {
        return new ResourceNotFoundException("ORDER_NOT_FOUND", "Order " + orderNumber + " was not found");
    }
}
