package com.example.ordering.order.service;

import com.example.ordering.cart.domain.CartItem;
import com.example.ordering.common.exception.InsufficientInventoryException;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderItem;
import com.example.ordering.order.repository.OrderItemRepository;
import com.example.ordering.product.domain.Product;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class OrderInventoryAllocationService {

    private final InventoryRepository inventoryRepository;
    private final OrderItemRepository orderItemRepository;

    public OrderInventoryAllocationService(
        InventoryRepository inventoryRepository,
        OrderItemRepository orderItemRepository
    ) {
        this.inventoryRepository = inventoryRepository;
        this.orderItemRepository = orderItemRepository;
    }

    public void deduct(List<CartItem> cartItems) {
        Map<Long, Inventory> inventoryByProduct = inventoryByProduct(
            cartItems.stream().map(item -> item.getProduct().getId()).toList()
        );
        for (CartItem item : cartItems) {
            Product product = item.getProduct();
            Inventory inventory = inventoryByProduct.get(product.getId());
            if (inventory == null) {
                throw new InsufficientInventoryException(
                    product.getPublicId(), product.getName(), item.getQuantity(), 0
                );
            }
            inventory.deduct(item.getQuantity());
        }
        inventoryRepository.flush();
    }

    public List<OrderItem> restore(CustomerOrder order) {
        List<OrderItem> items = orderItemRepository.findDetailedByOrderId(order.getId());
        restore(order, items);
        return items;
    }

    public void restore(CustomerOrder order, List<OrderItem> items) {
        if (!order.isInventoryDeducted()) {
            return;
        }
        Map<Long, Inventory> inventoryByProduct = inventoryByProduct(
            items.stream().map(item -> item.getProduct().getId()).toList()
        );
        for (OrderItem item : items) {
            Inventory inventory = inventoryByProduct.get(item.getProduct().getId());
            if (inventory == null) {
                throw new IllegalStateException("Inventory is missing for an ordered product");
            }
            inventory.restore(item.getQuantity());
        }
        inventoryRepository.flush();
        order.markInventoryRestored();
    }

    private Map<Long, Inventory> inventoryByProduct(List<Long> productIds) {
        return inventoryRepository.findForProducts(productIds).stream()
            .collect(Collectors.toMap(Inventory::getProductId, Function.identity()));
    }
}
