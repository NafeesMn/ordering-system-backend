package com.example.ordering.inventory.domain;

import com.example.ordering.common.exception.InsufficientInventoryException;
import com.example.ordering.common.exception.InventoryConflictException;
import com.example.ordering.product.domain.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "inventory")
public class Inventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, unique = true)
    private Product product;

    @Column(nullable = false)
    private int quantity;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Inventory() {
    }

    public Inventory(Product product, int quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Inventory quantity cannot be negative");
        }
        this.product = product;
        this.quantity = quantity;
    }

    @PrePersist
    @PreUpdate
    void updateTimestamp() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getProductId() {
        return product.getId();
    }

    public Product getProduct() {
        return product;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void deduct(int requestedQuantity) {
        if (requestedQuantity <= 0) {
            throw new IllegalArgumentException("Deduction quantity must be positive");
        }
        if (quantity < requestedQuantity) {
            throw new InsufficientInventoryException(
                product.getPublicId(), product.getName(), requestedQuantity, quantity
            );
        }
        quantity -= requestedQuantity;
    }

    public void restore(int restoredQuantity) {
        if (restoredQuantity <= 0) {
            throw new IllegalArgumentException("Restoration quantity must be positive");
        }
        try {
            quantity = Math.addExact(quantity, restoredQuantity);
        } catch (ArithmeticException exception) {
            throw new InventoryConflictException("Inventory quantity exceeds the supported range");
        }
    }

    public void replaceQuantity(int newQuantity, long expectedVersion) {
        if (newQuantity < 0) {
            throw new IllegalArgumentException("Inventory quantity cannot be negative");
        }
        if (version != expectedVersion) {
            throw new InventoryConflictException("Inventory changed; refresh before updating it again");
        }
        quantity = newQuantity;
    }
}
