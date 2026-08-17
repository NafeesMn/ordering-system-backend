package com.example.ordering.common.exception;

public class DomainAuthenticationException extends RuntimeException {

    private final String code;

    public DomainAuthenticationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
