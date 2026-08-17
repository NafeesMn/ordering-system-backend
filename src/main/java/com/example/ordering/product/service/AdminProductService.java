package com.example.ordering.product.service;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.domain.Category;
import com.example.ordering.category.repository.CategoryRepository;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.product.domain.Product;
import com.example.ordering.product.dto.AdminProductResponse;
import com.example.ordering.product.dto.CreateProductRequest;
import com.example.ordering.product.dto.UpdateProductRequest;
import com.example.ordering.product.repository.ProductRepository;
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
public class AdminProductService {

    private static final String CURRENCY = "MYR";

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryRepository inventoryRepository;

    public AdminProductService(
        ProductRepository productRepository,
        CategoryRepository categoryRepository,
        InventoryRepository inventoryRepository
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminProductResponse> find(int page, int size, String search, CatalogStatus status) {
        Page<Product> products = productRepository.findAdminProducts(
            normalizeSearch(search), status,
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name"))
        );
        Map<Long, Inventory> inventoryByProduct = products.isEmpty()
            ? Map.of()
            : inventoryRepository.findForProducts(
                products.getContent().stream().map(Product::getId).toList()
            ).stream().collect(Collectors.toMap(Inventory::getProductId, Function.identity()));
        return PageResponse.from(products.map(product -> toResponse(product, inventoryByProduct.get(product.getId()))));
    }

    @Transactional
    public AdminProductResponse create(CreateProductRequest request) {
        Category category = requireCategory(request.categoryId());
        Product product = productRepository.saveAndFlush(new Product(
            category, normalizeRequired(request.name()), normalizeNullable(request.description()),
            request.price(), normalizeNullable(request.imageUrl())
        ));
        Inventory inventory = inventoryRepository.saveAndFlush(new Inventory(product, request.initialQuantity()));
        return toResponse(product, inventory);
    }

    @Transactional
    public AdminProductResponse update(UUID productId, UpdateProductRequest request) {
        Product product = requireProduct(productId);
        Category category = requireCategory(request.categoryId());
        product.update(
            category, normalizeRequired(request.name()), normalizeNullable(request.description()),
            request.price(), normalizeNullable(request.imageUrl())
        );
        productRepository.saveAndFlush(product);
        return toResponse(product, requireInventory(product));
    }

    @Transactional
    public AdminProductResponse changeStatus(UUID productId, CatalogStatus status) {
        Product product = requireProduct(productId);
        product.changeStatus(status);
        productRepository.saveAndFlush(product);
        return toResponse(product, requireInventory(product));
    }

    private Product requireProduct(UUID productId) {
        return productRepository.findAdminProduct(productId).orElseThrow(() -> new ResourceNotFoundException(
            "PRODUCT_NOT_FOUND", "Product was not found"
        ));
    }

    private Category requireCategory(UUID categoryId) {
        return categoryRepository.findByPublicId(categoryId).orElseThrow(() -> new ResourceNotFoundException(
            "CATEGORY_NOT_FOUND", "Category was not found"
        ));
    }

    private Inventory requireInventory(Product product) {
        return inventoryRepository.findForProduct(product.getId()).orElseThrow(() -> new ResourceNotFoundException(
            "INVENTORY_NOT_FOUND", "Inventory was not found"
        ));
    }

    private AdminProductResponse toResponse(Product product, Inventory inventory) {
        return new AdminProductResponse(
            product.getPublicId(), product.getCategory().getPublicId(), product.getCategory().getName(),
            product.getName(), product.getDescription(), product.getPrice(), CURRENCY, product.getImageUrl(),
            product.getStatus(), inventory == null ? 0 : inventory.getQuantity(),
            product.getCreatedAt(), product.getUpdatedAt()
        );
    }

    private String normalizeRequired(String value) {
        return value.trim();
    }

    private String normalizeNullable(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String normalizeSearch(String value) {
        return value == null ? "" : value.trim();
    }
}
