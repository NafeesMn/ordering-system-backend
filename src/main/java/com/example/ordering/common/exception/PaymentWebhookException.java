package com.example.ordering.common.exception;

public class PaymentWebhookException extends RuntimeException {

    private final String code;

    public PaymentWebhookException(String code, String message) {
        super(message);
        this.code = code;
    }

    public PaymentWebhookException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
