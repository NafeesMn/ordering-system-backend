package com.example.ordering.payment.service;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.gateway.SandboxPaymentGateway;
import com.example.ordering.payment.webhook.PaymentWebhookService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Profile("demo")
@ConditionalOnProperty(prefix = "app.payment.sandbox", name = "enabled", havingValue = "true")
@Service
public class SandboxPaymentSimulationService {

    private final PaymentLifecycleService lifecycleService;
    private final PaymentWebhookService webhookService;
    private final SandboxPaymentGateway sandboxGateway;
    private final ObjectMapper objectMapper;

    public SandboxPaymentSimulationService(
        PaymentLifecycleService lifecycleService,
        PaymentWebhookService webhookService,
        SandboxPaymentGateway sandboxGateway,
        ObjectMapper objectMapper
    ) {
        this.lifecycleService = lifecycleService;
        this.webhookService = webhookService;
        this.sandboxGateway = sandboxGateway;
        this.objectMapper = objectMapper;
    }

    public PaymentResponse simulate(UUID userPublicId, String transactionId, boolean success) {
        Payment payment = lifecycleService.findOwnedByProviderTransaction(
            userPublicId, SandboxPaymentGateway.PROVIDER, transactionId
        );
        String payload = payload(payment, transactionId, success);
        webhookService.process(
            SandboxPaymentGateway.PROVIDER,
            payload,
            Map.of(SandboxPaymentGateway.SIGNATURE_HEADER, sandboxGateway.sign(payload))
        );
        return lifecycleService.findOwned(userPublicId, payment.getPublicId());
    }

    private String payload(Payment payment, String transactionId, boolean success) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("eventId", "evt_demo_" + UUID.randomUUID().toString().replace("-", ""));
            event.put("eventType", success ? "payment.succeeded" : "payment.failed");
            event.put("transactionId", transactionId);
            event.put("amount", payment.getAmount());
            event.put("currency", payment.getCurrency());
            return objectMapper.writeValueAsString(event);
        } catch (RuntimeException exception) {
            throw new PaymentGatewayException(
                "PAYMENT_GATEWAY_ERROR",
                "Sandbox payment event could not be created",
                exception
            );
        }
    }
}
