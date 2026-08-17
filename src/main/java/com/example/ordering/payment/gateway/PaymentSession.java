package com.example.ordering.payment.gateway;

public record PaymentSession(String providerTransactionId, String paymentUrl) {
}
