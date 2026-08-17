package com.example.ordering.common.exception;

import java.util.UUID;

public class InsufficientInventoryException extends RuntimeException {

    private final UUID productId;
    private final int requestedQuantity;
    private final int availableQuantity;

    public InsufficientInventoryException(
        UUID productId,
        String productName,
        int requestedQuantity,
        int availableQuantity
    ) {
        super("Insufficient inventory for " + productName);
        this.productId = productId;
        this.requestedQuantity = requestedQuantity;
        this.availableQuantity = availableQuantity;
    }

    public String getCode() {
        return "INSUFFICIENT_INVENTORY";
    }

    public UUID getProductId() {
        return productId;
    }

    public int getRequestedQuantity() {
        return requestedQuantity;
    }

    public int getAvailableQuantity() {
        return availableQuantity;
    }
}
