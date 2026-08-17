package com.example.ordering.cart.service;

import com.example.ordering.cart.domain.Cart;
import com.example.ordering.cart.domain.CartItem;
import com.example.ordering.cart.dto.AddCartItemRequest;
import com.example.ordering.cart.dto.CartItemResponse;
import com.example.ordering.cart.dto.CartResponse;
import com.example.ordering.cart.dto.UpdateCartItemRequest;
import com.example.ordering.cart.repository.CartItemRepository;
import com.example.ordering.cart.repository.CartRepository;
import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.common.exception.CartOperationException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.product.domain.Product;
import com.example.ordering.product.repository.ProductRepository;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {

    private static final String CURRENCY = "MYR";
    private static final int MAX_ITEM_QUANTITY = 99;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final UserRepository userRepository;

    public CartService(
        CartRepository cartRepository,
        CartItemRepository cartItemRepository,
        ProductRepository productRepository,
        InventoryRepository inventoryRepository,
        UserRepository userRepository
    ) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CartResponse getCart(UUID userPublicId) {
        return toResponse(getOrCreateCart(userPublicId));
    }

    @Transactional
    public CartResponse addItem(UUID userPublicId, AddCartItemRequest request) {
        Cart cart = getOrCreateLockedCart(userPublicId);
        Product product = productRepository.findCatalogProduct(request.productId(), CatalogStatus.ACTIVE)
            .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Product was not found"));

        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId(), product.getId())
            .orElseGet(() -> new CartItem(cart, product, 0));
        int newQuantity = item.getQuantity() + request.quantity();
        validateQuantity(newQuantity);
        item.setQuantity(newQuantity);
        cartItemRepository.save(item);
        cart.touch();
        cartRepository.save(cart);
        return toResponse(cart);
    }

    @Transactional
    public CartResponse updateItem(UUID userPublicId, UUID itemPublicId, UpdateCartItemRequest request) {
        Cart cart = requireLockedCart(userPublicId);
        CartItem item = cartItemRepository.findByPublicIdAndCartUserPublicId(itemPublicId, userPublicId)
            .orElseThrow(() -> new ResourceNotFoundException("CART_ITEM_NOT_FOUND", "Cart item was not found"));
        validateQuantity(request.quantity());
        item.setQuantity(request.quantity());
        cart.touch();
        return toResponse(cart);
    }

    @Transactional
    public CartResponse removeItem(UUID userPublicId, UUID itemPublicId) {
        Cart cart = requireLockedCart(userPublicId);
        CartItem item = cartItemRepository.findByPublicIdAndCartUserPublicId(itemPublicId, userPublicId)
            .orElseThrow(() -> new ResourceNotFoundException("CART_ITEM_NOT_FOUND", "Cart item was not found"));
        cartItemRepository.delete(item);
        cartItemRepository.flush();
        cart.touch();
        return toResponse(cart);
    }

    private Cart getOrCreateCart(UUID userPublicId) {
        User user = requireUser(userPublicId);
        cartRepository.createIfMissing(UUID.randomUUID(), user.getId());
        return cartRepository.findByUserPublicId(userPublicId)
            .orElseThrow(() -> new IllegalStateException("Cart creation did not persist"));
    }

    private Cart getOrCreateLockedCart(UUID userPublicId) {
        User user = requireUser(userPublicId);
        cartRepository.createIfMissing(UUID.randomUUID(), user.getId());
        return cartRepository.findByUserPublicIdForUpdate(userPublicId)
            .orElseThrow(() -> new IllegalStateException("Cart creation did not persist"));
    }

    private Cart requireLockedCart(UUID userPublicId) {
        return cartRepository.findByUserPublicIdForUpdate(userPublicId)
            .orElseThrow(() -> new ResourceNotFoundException("CART_NOT_FOUND", "Cart was not found"));
    }

    private User requireUser(UUID userPublicId) {
        return userRepository.findByPublicId(userPublicId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User was not found"));
    }

    private void validateQuantity(int quantity) {
        if (quantity < 1 || quantity > MAX_ITEM_QUANTITY) {
            throw new CartOperationException("INVALID_CART_QUANTITY", "Cart quantity must be between 1 and 99");
        }
    }

    private CartResponse toResponse(Cart cart) {
        List<CartItem> items = cartItemRepository.findDetailedByCartId(cart.getId());
        Map<Long, Inventory> inventory = items.isEmpty()
            ? Map.of()
            : inventoryRepository.findForProducts(items.stream().map(item -> item.getProduct().getId()).toList())
                .stream().collect(Collectors.toMap(Inventory::getProductId, Function.identity()));

        List<CartItemResponse> responses = items.stream().map(item -> {
            Product product = item.getProduct();
            BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            int availableQuantity = inventory.containsKey(product.getId())
                ? inventory.get(product.getId()).getQuantity()
                : 0;
            boolean available = product.getStatus() == CatalogStatus.ACTIVE
                && product.getCategory().getStatus() == CatalogStatus.ACTIVE;
            return new CartItemResponse(
                item.getPublicId(), product.getPublicId(), product.getName(), product.getImageUrl(),
                product.getPrice(), item.getQuantity(), subtotal, availableQuantity, available
            );
        }).toList();

        BigDecimal subtotal = responses.stream()
            .map(CartItemResponse::subtotal)
            .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        int itemCount = responses.stream().mapToInt(CartItemResponse::quantity).sum();
        return new CartResponse(cart.getPublicId(), responses, itemCount, subtotal, CURRENCY, cart.getUpdatedAt());
    }
}
