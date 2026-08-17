package com.example.ordering.order.service;

import com.example.ordering.cart.domain.Cart;
import com.example.ordering.cart.domain.CartItem;
import com.example.ordering.cart.repository.CartItemRepository;
import com.example.ordering.cart.repository.CartRepository;
import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.common.exception.CartOperationException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.metrics.BusinessMetrics;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderItem;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.OrderStatusHistory;
import com.example.ordering.order.dto.OrderDetailResponse;
import com.example.ordering.order.dto.OrderItemResponse;
import com.example.ordering.order.dto.OrderStatusHistoryResponse;
import com.example.ordering.order.dto.OrderSummaryResponse;
import com.example.ordering.order.repository.OrderItemRepository;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.product.domain.Product;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final String CURRENCY = "MYR";

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final OrderInventoryAllocationService inventoryAllocationService;
    private final OrderPricingService pricingService;
    private final OrderNumberGenerator orderNumberGenerator;
    private final BusinessMetrics businessMetrics;

    public OrderService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        CartRepository cartRepository,
        CartItemRepository cartItemRepository,
        UserRepository userRepository,
        OrderInventoryAllocationService inventoryAllocationService,
        OrderPricingService pricingService,
        OrderNumberGenerator orderNumberGenerator,
        BusinessMetrics businessMetrics
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.userRepository = userRepository;
        this.inventoryAllocationService = inventoryAllocationService;
        this.pricingService = pricingService;
        this.orderNumberGenerator = orderNumberGenerator;
        this.businessMetrics = businessMetrics;
    }

    @Transactional
    public OrderDetailResponse createOrder(UUID userPublicId) {
        User user = requireUser(userPublicId);
        Cart cart = cartRepository.findByUserPublicIdForUpdate(userPublicId)
            .orElseThrow(() -> new CartOperationException("EMPTY_CART", "Add at least one item before checkout"));
        List<CartItem> cartItems = cartItemRepository.findDetailedByCartId(cart.getId());
        if (cartItems.isEmpty()) {
            throw new CartOperationException("EMPTY_CART", "Add at least one item before checkout");
        }
        cartItems.forEach(this::validateAvailable);
        inventoryAllocationService.deduct(cartItems);

        BigDecimal rawSubtotal = cartItems.stream()
            .map(item -> item.getProduct().getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        OrderPricingService.OrderTotals totals = pricingService.calculate(rawSubtotal);
        CustomerOrder order = orderRepository.saveAndFlush(new CustomerOrder(
            orderNumberGenerator.generate(), user, totals.subtotal(), totals.tax(),
            totals.deliveryFee(), totals.totalAmount(), CURRENCY
        ));

        List<OrderItem> orderItems = cartItems.stream()
            .map(item -> new OrderItem(order, item.getProduct(), item.getQuantity()))
            .toList();
        orderItemRepository.saveAll(orderItems);
        historyRepository.save(new OrderStatusHistory(order, null, OrderStatus.PENDING_PAYMENT, user));
        cartItemRepository.deleteAllInBatch(cartItems);
        cart.touch();
        cartRepository.save(cart);
        businessMetrics.orderCreated();
        log.atInfo()
            .addKeyValue("event", "order_created")
            .addKeyValue("orderNumber", order.getOrderNumber())
            .addKeyValue("userId", user.getPublicId())
            .addKeyValue("amount", order.getTotalAmount())
            .addKeyValue("currency", order.getCurrency())
            .log("Order created");
        return toDetail(order, orderItems, historyRepository.findDetailedByOrderId(order.getId()));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> findOrders(UUID userPublicId, int page, int size) {
        Page<CustomerOrder> orders = orderRepository.findByUserPublicId(
            userPublicId,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        return PageResponse.from(orders.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse findOrder(UUID userPublicId, String orderNumber) {
        CustomerOrder order = requireOwnedOrder(userPublicId, orderNumber);
        return loadDetail(order);
    }

    @Transactional
    public OrderDetailResponse cancelOrder(UUID userPublicId, String orderNumber) {
        User user = requireUser(userPublicId);
        CustomerOrder order = orderRepository.findOwnedForUpdate(orderNumber, userPublicId)
            .orElseThrow(() -> orderNotFound(orderNumber));
        OrderStatus previous = order.cancel();
        List<OrderItem> items = orderItemRepository.findDetailedByOrderId(order.getId());
        inventoryAllocationService.restore(order, items);
        orderRepository.save(order);
        historyRepository.saveAndFlush(new OrderStatusHistory(order, previous, OrderStatus.CANCELLED, user));
        return toDetail(order, items, historyRepository.findDetailedByOrderId(order.getId()));
    }

    private void validateAvailable(CartItem item) {
        Product product = item.getProduct();
        if (product.getStatus() != CatalogStatus.ACTIVE || product.getCategory().getStatus() != CatalogStatus.ACTIVE) {
            throw new CartOperationException(
                "CART_PRODUCT_UNAVAILABLE",
                "A product in the cart is no longer available"
            );
        }
    }

    private OrderDetailResponse loadDetail(CustomerOrder order) {
        return toDetail(
            order,
            orderItemRepository.findDetailedByOrderId(order.getId()),
            historyRepository.findDetailedByOrderId(order.getId())
        );
    }

    private OrderDetailResponse toDetail(
        CustomerOrder order,
        List<OrderItem> items,
        List<OrderStatusHistory> history
    ) {
        return new OrderDetailResponse(
            order.getOrderNumber(),
            items.stream().map(item -> new OrderItemResponse(
                item.getProduct().getPublicId(), item.getProductName(), item.getUnitPrice(),
                item.getQuantity(), item.getSubtotal()
            )).toList(),
            order.getSubtotal(), order.getTax(), order.getDeliveryFee(), order.getTotalAmount(),
            order.getCurrency(), order.getOrderStatus(), order.getPaymentStatus(),
            history.stream().map(entry -> new OrderStatusHistoryResponse(
                entry.getPreviousStatus(), entry.getNewStatus(), entry.getChangedBy(), entry.getCreatedAt()
            )).toList(),
            order.getCreatedAt(), order.getUpdatedAt(),
            order.getOrderStatus() == OrderStatus.PENDING_PAYMENT
                && order.getPaymentStatus() == com.example.ordering.order.domain.PaymentStatus.PENDING
        );
    }

    private OrderSummaryResponse toSummary(CustomerOrder order) {
        return new OrderSummaryResponse(
            order.getOrderNumber(), order.getTotalAmount(), order.getCurrency(),
            order.getOrderStatus(), order.getPaymentStatus(), order.getCreatedAt()
        );
    }

    private User requireUser(UUID userPublicId) {
        return userRepository.findByPublicId(userPublicId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User was not found"));
    }

    private CustomerOrder requireOwnedOrder(UUID userPublicId, String orderNumber) {
        return orderRepository.findByOrderNumberAndUserPublicId(orderNumber, userPublicId)
            .orElseThrow(() -> orderNotFound(orderNumber));
    }

    private ResourceNotFoundException orderNotFound(String orderNumber) {
        return new ResourceNotFoundException("ORDER_NOT_FOUND", "Order " + orderNumber + " was not found");
    }
}
