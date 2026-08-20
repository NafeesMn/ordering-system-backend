package com.example.ordering.payment.support;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.common.exception.PaymentWebhookException;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentRequest;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import com.example.ordering.payment.gateway.WebhookOutcome;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@TestConfiguration(proxyBeanMethods = false)
public class TestPaymentGatewayConfiguration {

    public static final String SIGNATURE_HEADER = "X-Test-Payment-Signature";
    public static final String WEBHOOK_SECRET = "test-only-payment-webhook-secret";

    @Bean
    @Primary
    PaymentGateway testPaymentGateway(ObjectMapper objectMapper) {
        return new TestPaymentGateway(objectMapper);
    }

    private static final class TestPaymentGateway implements PaymentGateway {

        private final ObjectMapper objectMapper;
        private final byte[] webhookSecret = WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8);

        private TestPaymentGateway(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
        }

        @Override
        public String provider() {
            return "bayarcash";
        }

        @Override
        public PaymentSession createPayment(PaymentRequest request) {
            String transactionId = "pi_test_" + UUID.randomUUID().toString().replace("-", "");
            return new PaymentSession(
                transactionId,
                "https://console.bayarcash-sandbox.com/payment-intent/" + transactionId
            );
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
                    eventId, transactionId, null, eventType, outcome, amount, currency, payload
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

        private byte[] signatureBytes(String payload) {
            try {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(webhookSecret, "HmacSHA256"));
                return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            } catch (Exception exception) {
                throw new PaymentGatewayException(
                    "PAYMENT_GATEWAY_ERROR",
                    "Test payment signing failed",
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
    }
}
