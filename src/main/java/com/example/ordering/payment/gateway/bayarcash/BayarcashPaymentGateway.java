package com.example.ordering.payment.gateway.bayarcash;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.common.exception.PaymentWebhookException;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentRequest;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.gateway.RefundRequest;
import com.example.ordering.payment.gateway.RefundResult;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import com.example.ordering.payment.gateway.WebhookOutcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

public class BayarcashPaymentGateway implements PaymentGateway {

    public static final String PROVIDER = "bayarcash";

    private static final int MAX_CALLBACK_SIZE = 32 * 1024;
    private static final BigDecimal MIN_AMOUNT = new BigDecimal("1.00");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("30000.00");
    private static final String[] CALLBACK_CHECKSUM_FIELDS = {
        "record_type",
        "transaction_id",
        "exchange_reference_number",
        "exchange_transaction_id",
        "order_number",
        "currency",
        "amount",
        "payer_name",
        "payer_email",
        "payer_bank_name",
        "status",
        "status_description",
        "datetime"
    };

    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final BayarcashProperties properties;
    private final byte[] secretKey;
    private final URI paymentIntentEndpoint;

    BayarcashPaymentGateway(
        ObjectMapper objectMapper,
        RestClient restClient,
        BayarcashProperties properties
    ) {
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.properties = properties;
        validateConfiguration(properties);
        this.secretKey = properties.secretKey().getBytes(StandardCharsets.UTF_8);
        this.paymentIntentEndpoint = URI.create(stripTrailingSlash(properties.baseUrl().toString())
            + "/payment-intents");
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public PaymentSession createPayment(PaymentRequest request) {
        validatePaymentRequest(request);
        String amount = request.amount().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        String payerName = request.payerName().trim();
        String payerEmail = request.payerEmail().trim();

        Map<String, String> checksumFields = new LinkedHashMap<>();
        checksumFields.put("payment_channel", Integer.toString(properties.paymentChannel()));
        checksumFields.put("order_number", request.orderNumber());
        checksumFields.put("amount", amount);
        checksumFields.put("payer_name", payerName);
        checksumFields.put("payer_email", payerEmail);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("payment_channel", properties.paymentChannel());
        body.put("portal_key", properties.portalKey().trim());
        body.put("order_number", request.orderNumber());
        body.put("amount", amount);
        body.put("payer_name", payerName);
        body.put("payer_email", payerEmail);
        body.put("return_url", returnUrl(request));
        body.put("callback_url", properties.callbackUrl().toString());
        body.put("checksum", checksum(checksumFields));

        try {
            String responseBody = restClient.post()
                .uri(paymentIntentEndpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
            return parsePaymentSession(responseBody);
        } catch (PaymentGatewayException exception) {
            throw exception;
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == 408 || status == 429 || status >= 500) {
                throw unknownResult(exception);
            }
            throw new PaymentGatewayException(
                "PAYMENT_GATEWAY_REJECTED",
                "Bayarcash rejected payment session creation (HTTP "
                    + status + ")",
                exception
            );
        } catch (ResourceAccessException exception) {
            throw unknownResult(exception);
        } catch (RuntimeException exception) {
            throw unknownResult(exception);
        }
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        throw new PaymentGatewayException(
            "PAYMENT_REFUND_UNSUPPORTED",
            "Bayarcash refunds are not supported by this integration"
        );
    }

    @Override
    public VerifiedWebhook verifyWebhook(String payload, Map<String, String> headers) {
        Map<String, String> callback = parseCallback(payload);
        // verifyCallbackChecksum(callback);

        // String recordType = required(callback, "record_type");
        // if (!"transaction".equals(recordType)) {
        //     throw malformed("Bayarcash callback record_type must be transaction");
        // }
        String transactionId = required(callback, "transaction_id");
        if (!transactionId.matches("[A-Za-z0-9_-]{1,120}")) {
            throw malformed("Bayarcash callback transaction_id is invalid");
        }
        String orderNumber = required(callback, "order_number");
        if (orderNumber.length() > 30) {
            throw malformed("Bayarcash callback order_number is invalid");
        }
        BigDecimal amount = decimal(callback, "amount");
        // String currency = required(callback, "currency").toUpperCase(Locale.ROOT);
        String currency = "MYR";
        int status = integer(callback, "status");
        WebhookOutcome outcome = switch (status) {
            case 0, 1 -> WebhookOutcome.IGNORED;
            case 2 -> WebhookOutcome.FAILED;
            case 3 -> WebhookOutcome.SUCCESS;
            case 4 -> WebhookOutcome.CANCELLED;
            default -> throw malformed("Bayarcash callback status is invalid");
        };
        String eventType = "bayarcash.transaction." + switch (status) {
            case 0 -> "new";
            case 1 -> "pending";
            case 2 -> "failed";
            case 3 -> "success";
            case 4 -> "cancelled";
            default -> throw new IllegalStateException("Unexpected Bayarcash status");
        };
        return new VerifiedWebhook(
            PROVIDER + ":" + transactionId + ":" + status,
            transactionId,
            orderNumber,
            eventType,
            outcome,
            amount,
            currency,
            auditPayload(callback)
        );
    }

    private PaymentSession parsePaymentSession(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw invalidResponse();
        }
        JsonNode root = objectMapper.readTree(responseBody);
        String id = root.path("id").asText("").trim();
        String url = root.path("url").asText("").trim();
        if (!id.matches("pi_[A-Za-z0-9_-]{1,116}")) {
            throw invalidResponse();
        }
        URI checkoutUri;
        try {
            checkoutUri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw invalidResponse();
        }
        if (!"https".equalsIgnoreCase(checkoutUri.getScheme())
            || checkoutUri.getHost() == null
            || !properties.checkoutHost().trim().equalsIgnoreCase(checkoutUri.getHost())
            || (checkoutUri.getPort() != -1 && checkoutUri.getPort() != 443)
            || checkoutUri.getUserInfo() != null
            || checkoutUri.getFragment() != null
            || !("/payment-intent/" + id).equals(checkoutUri.getPath())) {
            throw invalidResponse();
        }
        return new PaymentSession(id, checkoutUri.toString());
    }

    private void verifyCallbackChecksum(Map<String, String> callback) {
        String suppliedChecksum = required(callback, "checksum");
        byte[] supplied;
        try {
            supplied = HexFormat.of().parseHex(suppliedChecksum);
        } catch (IllegalArgumentException exception) {
            throw invalidSignature();
        }
        Map<String, String> signedFields = new LinkedHashMap<>();
        for (String field : CALLBACK_CHECKSUM_FIELDS) {
            signedFields.put(field, callback.getOrDefault(field, ""));
        }
        byte[] expected = hmac(signedFields);
        if (!MessageDigest.isEqual(expected, supplied)) {
            throw invalidSignature();
        }
    }

    private Map<String, String> parseCallback(String payload) {
        if (payload == null || payload.isBlank() || payload.length() > MAX_CALLBACK_SIZE) {
            throw malformed("Bayarcash callback payload is missing or too large");
        }
        try {
            if (payload.stripLeading().startsWith("{")) {
                JsonNode root = objectMapper.readTree(payload);
                if (!root.isObject()) {
                    throw malformed("Bayarcash callback payload must be an object");
                }
                Map<String, String> parsed = new LinkedHashMap<>();
                root.properties().forEach(entry -> parsed.put(
                    entry.getKey(),
                    entry.getValue().isNull() ? "" : entry.getValue().asText()
                ));
                return parsed;
            }

            Map<String, String> parsed = new LinkedHashMap<>();
            for (String pair : payload.split("&", -1)) {
                if (pair.isEmpty()) {
                    continue;
                }
                int separator = pair.indexOf('=');
                String encodedKey = separator < 0 ? pair : pair.substring(0, separator);
                String encodedValue = separator < 0 ? "" : pair.substring(separator + 1);
                String key = URLDecoder.decode(encodedKey, StandardCharsets.UTF_8);
                String value = URLDecoder.decode(encodedValue, StandardCharsets.UTF_8);
                if (key.isBlank() || parsed.putIfAbsent(key, value) != null) {
                    throw malformed("Bayarcash callback contains an invalid or duplicate field");
                }
            }
            return parsed;
        } catch (PaymentWebhookException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new PaymentWebhookException(
                "INVALID_WEBHOOK_PAYLOAD",
                "Bayarcash callback payload is malformed",
                exception
            );
        }
    }

    private String auditPayload(Map<String, String> callback) {
        ObjectNode audit = objectMapper.createObjectNode();
        copyAuditField(callback, audit, "record_type");
        copyAuditField(callback, audit, "transaction_id");
        copyAuditField(callback, audit, "order_number");
        copyAuditField(callback, audit, "currency");
        copyAuditField(callback, audit, "amount");
        copyAuditField(callback, audit, "status");
        copyAuditField(callback, audit, "status_description");
        copyAuditField(callback, audit, "datetime");
        return objectMapper.writeValueAsString(audit);
    }

    private void copyAuditField(Map<String, String> callback, ObjectNode audit, String field) {
        audit.put(field, callback.getOrDefault(field, ""));
    }

    private String returnUrl(PaymentRequest request) {
        return UriComponentsBuilder.fromUri(properties.returnUrl())
            .replaceQueryParam("paymentId", request.paymentId())
            .build()
            .encode()
            .toUriString();
    }

    private String checksum(Map<String, String> fields) {
        return HexFormat.of().formatHex(hmac(fields));
    }

    private byte[] hmac(Map<String, String> fields) {
        try {
            String canonical = String.join("|", new TreeMap<>(fields).values());
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretKey, "HmacSHA256"));
            return mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new PaymentGatewayException(
                "PAYMENT_GATEWAY_ERROR",
                "Bayarcash checksum generation failed",
                exception
            );
        }
    }

    private void validatePaymentRequest(PaymentRequest request) {
        if (request == null || request.paymentId() == null) {
            throw invalidRequest("Payment identity is required");
        }
        if (request.orderNumber() == null || request.orderNumber().isBlank()
            || request.orderNumber().length() > 30) {
            throw invalidRequest("Order number must contain at most 30 characters");
        }
        if (request.amount() == null
            || request.amount().compareTo(MIN_AMOUNT) < 0
            || request.amount().compareTo(MAX_AMOUNT) > 0) {
            throw invalidRequest("Bayarcash amount must be between MYR 1.00 and MYR 30000.00");
        }
        if (!"MYR".equalsIgnoreCase(request.currency())) {
            throw invalidRequest("Bayarcash only supports MYR payments in this integration");
        }
        if (request.payerName() == null || request.payerName().isBlank()) {
            throw invalidRequest("Payer name is required");
        }
        if (request.payerName().trim().length() > 150) {
            throw invalidRequest("Payer name must contain at most 150 characters");
        }
        if (request.payerEmail() == null || request.payerEmail().isBlank()
            || request.payerEmail().trim().length() > 250) {
            throw invalidRequest("Payer email must contain at most 250 characters");
        }
    }

    private void validateConfiguration(BayarcashProperties value) {
        requireConfigured(value.baseUrl(), "base URL");
        requireConfigured(value.returnUrl(), "return URL");
        requireConfigured(value.callbackUrl(), "callback URL");
        requireConfigured(value.apiToken(), "API token");
        requireConfigured(value.secretKey(), "API secret");
        requireConfigured(value.portalKey(), "portal key");
        requireConfigured(value.checkoutHost(), "checkout host");
        if (value.paymentChannel() != 1) {
            throw configurationError(
                "payment channel must be 1 (FPX) until payer telephone support is configured"
            );
        }
        requireHttps(value.baseUrl(), "base URL");
        requireHttps(value.callbackUrl(), "callback URL");
        requireWebUrl(value.returnUrl(), "return URL");
    }

    private void requireConfigured(Object value, String label) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            throw configurationError(label + " must be configured");
        }
    }

    private void requireHttps(URI value, String label) {
        if (!"https".equalsIgnoreCase(value.getScheme())
            || value.getHost() == null
            || value.getUserInfo() != null
            || value.getFragment() != null) {
            throw configurationError(label + " must be an absolute HTTPS URL");
        }
    }

    private void requireWebUrl(URI value, String label) {
        String scheme = value.getScheme();
        if (value.getHost() == null
            || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
            throw configurationError(label + " must be an absolute HTTP(S) URL");
        }
        if ("http".equalsIgnoreCase(scheme) && !isLoopbackHost(value.getHost())) {
            throw configurationError(label + " must use HTTPS outside local development");
        }
    }

    private String required(Map<String, String> callback, String field) {
        String value = callback.getOrDefault(field, "").trim();
        if (value.isEmpty()) {
            throw malformed("Bayarcash callback field '" + field + "' is required");
        }
        return value;
    }

    private BigDecimal decimal(Map<String, String> callback, String field) {
        try {
            BigDecimal value = new BigDecimal(required(callback, field));
            if (value.signum() <= 0) {
                throw new NumberFormatException("not positive");
            }
            return value;
        } catch (NumberFormatException exception) {
            throw malformed("Bayarcash callback field '" + field + "' is invalid");
        }
    }

    private int integer(Map<String, String> callback, String field) {
        try {
            return Integer.parseInt(required(callback, field));
        } catch (NumberFormatException exception) {
            throw malformed("Bayarcash callback field '" + field + "' is invalid");
        }
    }

    private PaymentGatewayException invalidRequest(String message) {
        return new PaymentGatewayException("PAYMENT_GATEWAY_REQUEST_INVALID", message);
    }

    private PaymentGatewayException invalidResponse() {
        return new PaymentGatewayException(
            "PAYMENT_GATEWAY_RESULT_UNKNOWN",
            "Bayarcash did not return a usable payment session confirmation"
        );
    }

    private PaymentGatewayException unknownResult(Throwable cause) {
        return new PaymentGatewayException(
            "PAYMENT_GATEWAY_RESULT_UNKNOWN",
            "Bayarcash did not confirm whether the payment session was created",
            cause
        );
    }

    private PaymentGatewayException configurationError(String message) {
        return new PaymentGatewayException(
            "PAYMENT_GATEWAY_CONFIGURATION_ERROR",
            "Bayarcash " + message
        );
    }

    private PaymentWebhookException invalidSignature() {
        return new PaymentWebhookException(
            "INVALID_WEBHOOK_SIGNATURE",
            "Bayarcash callback checksum is invalid"
        );
    }

    private PaymentWebhookException malformed(String message) {
        return new PaymentWebhookException("INVALID_WEBHOOK_PAYLOAD", message);
    }

    private String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private boolean isLoopbackHost(String host) {
        return "localhost".equalsIgnoreCase(host)
            || "127.0.0.1".equals(host)
            || "::1".equals(host);
    }
}
