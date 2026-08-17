package com.example.ordering.common.exception;

public class InvalidOrderStateException extends RuntimeException {

    private final String code;

    public InvalidOrderStateException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
