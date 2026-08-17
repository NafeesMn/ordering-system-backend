package com.example.ordering.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.ordering.common.exception.InsufficientInventoryException;
import com.example.ordering.common.exception.InventoryConflictException;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.product.domain.Product;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class InventoryTest {

    private final Product product = product();

    @Test
    void deductsAndRestoresWithoutAllowingNegativeStock() {
        Inventory inventory = new Inventory(product, 5);

        inventory.deduct(3);
        assertThat(inventory.getQuantity()).isEqualTo(2);

        inventory.restore(3);
        assertThat(inventory.getQuantity()).isEqualTo(5);

        assertThatThrownBy(() -> inventory.deduct(6))
            .isInstanceOf(InsufficientInventoryException.class)
            .hasMessage("Insufficient inventory for Test Product");
        assertThat(inventory.getQuantity()).isEqualTo(5);
    }

    @Test
    void rejectsAnAdministrativeWriteBasedOnAStaleVersion() {
        Inventory inventory = new Inventory(product, 5);

        assertThatThrownBy(() -> inventory.replaceQuantity(8, 1))
            .isInstanceOf(InventoryConflictException.class)
            .hasMessageContaining("refresh");
        assertThat(inventory.getQuantity()).isEqualTo(5);
    }

    private Product product() {
        Product product = Mockito.mock(Product.class);
        when(product.getPublicId()).thenReturn(UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1"));
        when(product.getName()).thenReturn("Test Product");
        return product;
    }
}
