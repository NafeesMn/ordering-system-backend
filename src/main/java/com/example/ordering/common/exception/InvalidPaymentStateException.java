package com.example.ordering.common.exception;

public class InvalidPaymentStateException extends RuntimeException {

    private final String code;

    public InvalidPaymentStateException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
