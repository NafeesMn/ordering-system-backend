package com.example.ordering.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.domain.Category;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.product.domain.Product;
import com.example.ordering.product.dto.ProductResponse;
import com.example.ordering.product.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private InventoryRepository inventoryRepository;

    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(productRepository, inventoryRepository);
    }

    @Test
    void returnsServerOwnedPriceAndBatchedInventory() {
        UUID productId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Product product = mock(Product.class);
        Category category = mock(Category.class);
        Inventory inventory = mock(Inventory.class);

        when(product.getId()).thenReturn(42L);
        when(product.getPublicId()).thenReturn(productId);
        when(product.getCategory()).thenReturn(category);
        when(product.getName()).thenReturn("Flat White");
        when(product.getDescription()).thenReturn("Silky steamed milk");
        when(product.getPrice()).thenReturn(new BigDecimal("12.50"));
        when(product.getImageUrl()).thenReturn("https://example.test/coffee.jpg");
        when(category.getPublicId()).thenReturn(categoryId);
        when(category.getName()).thenReturn("Coffee");
        when(inventory.getProductId()).thenReturn(42L);
        when(inventory.getQuantity()).thenReturn(7);

        when(productRepository.findCatalog(
            org.mockito.ArgumentMatchers.eq(CatalogStatus.ACTIVE),
            org.mockito.ArgumentMatchers.eq("flat"),
            org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(product)));
        when(inventoryRepository.findForProducts(List.of(42L))).thenReturn(List.of(inventory));

        PageResponse<ProductResponse> response = productService.findProducts(0, 20, " flat ", null);

        assertThat(response.totalElements()).isEqualTo(1);
        assertThat(response.content()).singleElement().satisfies(item -> {
            assertThat(item.publicId()).isEqualTo(productId);
            assertThat(item.price()).isEqualByComparingTo("12.50");
            assertThat(item.currency()).isEqualTo("MYR");
            assertThat(item.availableQuantity()).isEqualTo(7);
            assertThat(item.inStock()).isTrue();
        });
    }

    @Test
    void treatsMissingInventoryAsOutOfStock() {
        Product product = mock(Product.class);
        Category category = mock(Category.class);
        when(product.getId()).thenReturn(5L);
        when(product.getPublicId()).thenReturn(UUID.randomUUID());
        when(product.getCategory()).thenReturn(category);
        when(product.getPrice()).thenReturn(BigDecimal.ONE);
        when(category.getPublicId()).thenReturn(UUID.randomUUID());
        when(inventoryRepository.findForProduct(5L)).thenReturn(Optional.empty());
        when(productRepository.findCatalogProduct(
            product.getPublicId(),
            CatalogStatus.ACTIVE
        )).thenReturn(Optional.of(product));

        ProductResponse response = productService.findProduct(product.getPublicId());

        assertThat(response.availableQuantity()).isZero();
        assertThat(response.inStock()).isFalse();
    }
}
