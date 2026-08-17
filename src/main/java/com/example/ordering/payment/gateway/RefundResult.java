package com.example.ordering.payment.gateway;

public record RefundResult(String providerRefundId, boolean accepted) {
}
