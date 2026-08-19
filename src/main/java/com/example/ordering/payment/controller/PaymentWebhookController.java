package com.example.ordering.payment.controller;

import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.webhook.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks/payments")
public class PaymentWebhookController {

    private final PaymentWebhookService webhookService;

    public PaymentWebhookController(PaymentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping(
        value = "/{provider}",
        consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_FORM_URLENCODED_VALUE}
    )
    @Operation(summary = "Receive a signed payment-provider webhook")
    public PaymentWebhookResponse receive(
        @PathVariable String provider,
        @RequestBody String payload,
        @RequestHeader Map<String, String> headers
    ) {
        return webhookService.process(provider, payload, headers);
    }
}
