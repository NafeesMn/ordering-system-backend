package com.example.ordering.payment.gateway;

import java.math.BigDecimal;

public record RefundRequest(String providerTransactionId, BigDecimal amount, String currency) {
}
