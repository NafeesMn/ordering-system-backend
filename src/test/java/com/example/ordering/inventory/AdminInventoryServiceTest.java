package com.example.ordering.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.domain.Category;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.dto.InventoryResponse;
import com.example.ordering.inventory.dto.UpdateInventoryRequest;
import com.example.ordering.inventory.repository.InventoryRepository;
import com.example.ordering.inventory.service.AdminInventoryService;
import com.example.ordering.product.domain.Product;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminInventoryServiceTest {

    @Mock InventoryRepository inventoryRepository;

    @Test
    void replacesQuantityAgainstTheObservedVersionAndReturnsAuthoritativeState() {
        UUID productId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Product product = org.mockito.Mockito.mock(Product.class);
        Category category = org.mockito.Mockito.mock(Category.class);
        when(product.getPublicId()).thenReturn(productId);
        when(product.getName()).thenReturn("Test Product");
        when(product.getCategory()).thenReturn(category);
        when(product.getStatus()).thenReturn(CatalogStatus.ACTIVE);
        when(category.getPublicId()).thenReturn(categoryId);
        when(category.getName()).thenReturn("Test Category");
        Inventory inventory = new Inventory(product, 4);
        when(inventoryRepository.findDetailedForProduct(productId)).thenReturn(Optional.of(inventory));
        when(inventoryRepository.saveAndFlush(any(Inventory.class))).thenAnswer(invocation -> invocation.getArgument(0));
        AdminInventoryService service = new AdminInventoryService(inventoryRepository);

        InventoryResponse response = service.replaceQuantity(productId, new UpdateInventoryRequest(9, 0L));

        assertThat(response.productId()).isEqualTo(productId);
        assertThat(response.categoryId()).isEqualTo(categoryId);
        assertThat(response.quantity()).isEqualTo(9);
        assertThat(response.version()).isZero();
    }

    @Test
    void missingInventoryReturnsTheStableDomainFailure() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findDetailedForProduct(productId)).thenReturn(Optional.empty());
        AdminInventoryService service = new AdminInventoryService(inventoryRepository);

        assertThatThrownBy(() -> service.replaceQuantity(productId, new UpdateInventoryRequest(2, 0L)))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessageContaining("Inventory was not found");
    }
}
