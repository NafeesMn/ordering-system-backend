package com.example.ordering.payment.gateway;

import java.math.BigDecimal;

public record VerifiedWebhook(
    String providerEventId,
    String providerTransactionId,
    String orderNumber,
    String eventType,
    WebhookOutcome outcome,
    BigDecimal amount,
    String currency,
    String auditPayload
) {
}
