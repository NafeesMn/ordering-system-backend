package com.example.ordering.payment.gateway;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.common.exception.PaymentWebhookException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(prefix = "app.payment.sandbox", name = "enabled", havingValue = "true")
public class SandboxPaymentGateway implements PaymentGateway {

    public static final String PROVIDER = "sandbox";
    public static final String SIGNATURE_HEADER = "X-Sandbox-Signature";

    private final ObjectMapper objectMapper;
    private final byte[] webhookSecret;
    private final String resultBaseUrl;

    public SandboxPaymentGateway(
        ObjectMapper objectMapper,
        @Value("${app.payment.sandbox.webhook-secret}") String webhookSecret,
        @Value("${app.payment.sandbox.result-base-url}") String resultBaseUrl
    ) {
        if (webhookSecret == null || webhookSecret.length() < 24) {
            throw new IllegalStateException("Sandbox payment webhook secret must contain at least 24 characters");
        }
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret.getBytes(StandardCharsets.UTF_8);
        this.resultBaseUrl = resultBaseUrl;
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public PaymentSession createPayment(PaymentRequest request) {
        String transactionId = "txn_" + UUID.randomUUID().toString().replace("-", "");
        String separator = resultBaseUrl.contains("?") ? "&" : "?";
        String url = resultBaseUrl + separator
            + "paymentId=" + encode(request.paymentId().toString())
            + "&transactionId=" + encode(transactionId);
        return new PaymentSession(transactionId, url);
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        return new RefundResult("refund_" + UUID.randomUUID().toString().replace("-", ""), true);
    }

    @Override
    public VerifiedWebhook verifyWebhook(String payload, Map<String, String> headers) {
        String suppliedSignature = headers.entrySet().stream()
            .filter(entry -> SIGNATURE_HEADER.equalsIgnoreCase(entry.getKey()))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElse("");
        byte[] supplied;
        try {
            supplied = HexFormat.of().parseHex(suppliedSignature);
        } catch (IllegalArgumentException exception) {
            throw invalidSignature();
        }
        if (!MessageDigest.isEqual(signatureBytes(payload), supplied)) {
            throw invalidSignature();
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            String eventId = requiredText(root, "eventId");
            String eventType = requiredText(root, "eventType");
            String transactionId = requiredText(root, "transactionId");
            BigDecimal amount = root.required("amount").decimalValue();
            String currency = requiredText(root, "currency").toUpperCase(Locale.ROOT);
            WebhookOutcome outcome = switch (eventType) {
                case "payment.succeeded" -> WebhookOutcome.SUCCESS;
                case "payment.failed" -> WebhookOutcome.FAILED;
                default -> WebhookOutcome.IGNORED;
            };
            return new VerifiedWebhook(
                eventId,
                transactionId,
                null,
                eventType,
                outcome,
                amount,
                currency,
                payload
            );
        } catch (PaymentWebhookException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new PaymentWebhookException(
                "INVALID_WEBHOOK_PAYLOAD",
                "Payment webhook payload is malformed",
                exception
            );
        }
    }

    public String sign(String payload) {
        return HexFormat.of().formatHex(signatureBytes(payload));
    }

    private byte[] signatureBytes(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new PaymentGatewayException(
                "PAYMENT_GATEWAY_ERROR",
                "Sandbox payment signing failed",
                exception
            );
        }
    }

    private String requiredText(JsonNode root, String field) {
        String value = root.path(field).asText("").trim();
        if (value.isEmpty()) {
            throw new PaymentWebhookException(
                "INVALID_WEBHOOK_PAYLOAD",
                "Payment webhook field '" + field + "' is required"
            );
        }
        return value;
    }

    private PaymentWebhookException invalidSignature() {
        return new PaymentWebhookException(
            "INVALID_WEBHOOK_SIGNATURE",
            "Payment webhook signature is invalid"
        );
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
