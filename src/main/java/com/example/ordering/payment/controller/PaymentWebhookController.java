package com.example.ordering.payment.controller;

import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.webhook.PaymentWebhookService;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks/payments/bayarcash")
public class PaymentWebhookController {

    private final PaymentWebhookService webhookService;

    public PaymentWebhookController(PaymentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping(
        consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_FORM_URLENCODED_VALUE}
    )
    public PaymentWebhookResponse receive(
        @RequestBody String payload,
        @RequestHeader Map<String, String> headers
    ) {
        return webhookService.process(payload, headers);
    }
}
