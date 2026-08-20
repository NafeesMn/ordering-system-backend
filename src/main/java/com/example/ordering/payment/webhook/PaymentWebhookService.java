package com.example.ordering.payment.webhook;

import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PaymentWebhookService {

    private final PaymentGateway gateway;
    private final PaymentWebhookProcessor processor;

    public PaymentWebhookService(PaymentGateway gateway, PaymentWebhookProcessor processor) {
        this.gateway = gateway;
        this.processor = processor;
    }

    public PaymentWebhookResponse process(String payload, Map<String, String> headers) {
        VerifiedWebhook verified = gateway.verifyWebhook(payload, headers);
        return processor.process(gateway.provider(), verified);
    }
}
