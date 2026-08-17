package com.example.ordering.payment.dto;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import java.util.UUID;

public record PaymentWebhookResponse(
    String providerEventId,
    UUID paymentId,
    PaymentStatus paymentStatus,
    OrderStatus orderStatus,
    boolean duplicate
) {
}
