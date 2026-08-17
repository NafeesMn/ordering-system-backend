package com.example.ordering.order.domain;

public enum OrderStatus {
    PENDING_PAYMENT,
    PAYMENT_CONFIRMED,
    PREPARING,
    READY,
    COMPLETED,
    CANCELLED
}
