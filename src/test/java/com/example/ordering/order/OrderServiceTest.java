package com.example.ordering.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ordering.cart.domain.Cart;
import com.example.ordering.cart.domain.CartItem;
import com.example.ordering.cart.repository.CartItemRepository;
import com.example.ordering.cart.repository.CartRepository;
import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.domain.Category;
import com.example.ordering.common.exception.CartOperationException;
import com.example.ordering.common.metrics.BusinessMetrics;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.dto.OrderDetailResponse;
import com.example.ordering.order.repository.OrderItemRepository;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.order.service.OrderInventoryAllocationService;
import com.example.ordering.order.service.OrderNumberGenerator;
import com.example.ordering.order.service.OrderPricingService;
import com.example.ordering.order.service.OrderService;
import com.example.ordering.product.domain.Product;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderRepository orderRepository;
    @Mock OrderItemRepository orderItemRepository;
    @Mock OrderStatusHistoryRepository historyRepository;
    @Mock CartRepository cartRepository;
    @Mock CartItemRepository cartItemRepository;
    @Mock UserRepository userRepository;
    @Mock OrderInventoryAllocationService inventoryAllocationService;
    @Mock OrderNumberGenerator orderNumberGenerator;
    @Mock BusinessMetrics businessMetrics;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(
            orderRepository, orderItemRepository, historyRepository, cartRepository, cartItemRepository,
            userRepository, inventoryAllocationService, new OrderPricingService(), orderNumberGenerator,
            businessMetrics
        );
    }

    @Test
    void createsAuthoritativeSnapshotsAndRecordsTheBusinessOutcome() {
        UUID userId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        User user = org.mockito.Mockito.mock(User.class);
        Cart cart = org.mockito.Mockito.mock(Cart.class);
        Product product = org.mockito.Mockito.mock(Product.class);
        Category category = org.mockito.Mockito.mock(Category.class);
        when(user.getPublicId()).thenReturn(userId);
        when(userRepository.findByPublicId(userId)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserPublicIdForUpdate(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(7L);
        when(product.getPublicId()).thenReturn(productId);
        when(product.getName()).thenReturn("Test Tart");
        when(product.getPrice()).thenReturn(new BigDecimal("10.00"));
        when(product.getStatus()).thenReturn(CatalogStatus.ACTIVE);
        when(product.getCategory()).thenReturn(category);
        when(category.getStatus()).thenReturn(CatalogStatus.ACTIVE);
        CartItem cartItem = new CartItem(cart, product, 2);
        when(cartItemRepository.findDetailedByCartId(7L)).thenReturn(List.of(cartItem));
        when(orderNumberGenerator.generate()).thenReturn("ORD-UNIT-1");
        when(orderRepository.saveAndFlush(any(CustomerOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(historyRepository.findDetailedByOrderId(isNull())).thenReturn(List.of());

        OrderDetailResponse response = orderService.createOrder(userId);

        assertThat(response.subtotal()).isEqualByComparingTo("20.00");
        assertThat(response.tax()).isEqualByComparingTo("1.20");
        assertThat(response.deliveryFee()).isEqualByComparingTo("5.00");
        assertThat(response.totalAmount()).isEqualByComparingTo("26.20");
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.productId()).isEqualTo(productId);
            assertThat(item.productName()).isEqualTo("Test Tart");
            assertThat(item.unitPrice()).isEqualByComparingTo("10.00");
            assertThat(item.quantity()).isEqualTo(2);
        });
        verify(inventoryAllocationService).deduct(List.of(cartItem));
        verify(cartItemRepository).deleteAllInBatch(List.of(cartItem));
        verify(businessMetrics).orderCreated();
    }

    @Test
    void emptyCartFailsBeforeInventoryOrOrderMutation() {
        UUID userId = UUID.randomUUID();
        Cart cart = org.mockito.Mockito.mock(Cart.class);
        when(userRepository.findByPublicId(userId)).thenReturn(Optional.of(org.mockito.Mockito.mock(User.class)));
        when(cartRepository.findByUserPublicIdForUpdate(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(8L);
        when(cartItemRepository.findDetailedByCartId(8L)).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.createOrder(userId))
            .isInstanceOf(CartOperationException.class)
            .hasMessageContaining("Add at least one item");
        verify(inventoryAllocationService, never()).deduct(any());
        verify(orderRepository, never()).saveAndFlush(any());
        verify(businessMetrics, never()).orderCreated();
    }
}
