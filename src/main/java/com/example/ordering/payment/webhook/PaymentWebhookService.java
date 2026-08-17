package com.example.ordering.payment.webhook;

import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentGatewayRegistry;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PaymentWebhookService {

    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentWebhookProcessor processor;

    public PaymentWebhookService(PaymentGatewayRegistry gatewayRegistry, PaymentWebhookProcessor processor) {
        this.gatewayRegistry = gatewayRegistry;
        this.processor = processor;
    }

    public PaymentWebhookResponse process(String provider, String payload, Map<String, String> headers) {
        PaymentGateway gateway = gatewayRegistry.require(provider);
        VerifiedWebhook verified = gateway.verifyWebhook(payload, headers);
        return processor.process(gateway.provider(), verified, payload);
    }
}
