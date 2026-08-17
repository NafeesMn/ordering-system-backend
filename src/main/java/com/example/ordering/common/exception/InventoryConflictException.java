package com.example.ordering.common.exception;

public class InventoryConflictException extends RuntimeException {

    public InventoryConflictException(String message) {
        super(message);
    }

    public String getCode() {
        return "INVENTORY_CONFLICT";
    }
}
