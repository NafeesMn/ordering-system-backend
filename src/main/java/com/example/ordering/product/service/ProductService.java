package com.example.ordering.product.service;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.product.domain.Product;
import com.example.ordering.product.dto.ProductResponse;
import com.example.ordering.product.repository.ProductRepository;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private static final String CURRENCY = "MYR";

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;

    public ProductService(ProductRepository productRepository, InventoryRepository inventoryRepository) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> findProducts(
        int page,
        int size,
        String search,
        UUID categoryId
    ) {
        Page<Product> products = productRepository.findCatalog(
            CatalogStatus.ACTIVE,
            search == null ? "" : search.trim(),
            categoryId,
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name"))
        );

        Map<Long, Inventory> inventoryByProductId = findInventory(products.getContent());
        return PageResponse.from(products.map(product -> toResponse(
            product,
            inventoryByProductId.get(product.getId())
        )));
    }

    @Transactional(readOnly = true)
    public ProductResponse findProduct(UUID publicId) {
        Product product = productRepository.findCatalogProduct(publicId, CatalogStatus.ACTIVE)
            .orElseThrow(() -> new ResourceNotFoundException(
                "PRODUCT_NOT_FOUND",
                "Product was not found"
            ));
        Inventory inventory = inventoryRepository.findForProduct(product.getId()).orElse(null);
        return toResponse(product, inventory);
    }

    private Map<Long, Inventory> findInventory(Collection<Product> products) {
        if (products.isEmpty()) {
            return Map.of();
        }
        return inventoryRepository.findForProducts(
                products.stream().map(Product::getId).toList()
            ).stream()
            .collect(Collectors.toMap(Inventory::getProductId, Function.identity()));
    }

    private ProductResponse toResponse(Product product, Inventory inventory) {
        int quantity = inventory == null ? 0 : inventory.getQuantity();
        return new ProductResponse(
            product.getPublicId(),
            product.getCategory().getPublicId(),
            product.getCategory().getName(),
            product.getName(),
            product.getDescription(),
            product.getPrice(),
            CURRENCY,
            product.getImageUrl(),
            quantity,
            quantity > 0
        );
    }
}
