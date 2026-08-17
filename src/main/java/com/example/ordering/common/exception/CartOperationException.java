package com.example.ordering.common.exception;

public class CartOperationException extends RuntimeException {

    private final String code;

    public CartOperationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
