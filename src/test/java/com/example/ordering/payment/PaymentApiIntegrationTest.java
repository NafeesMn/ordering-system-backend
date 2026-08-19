package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/demo",
        "app.security.jwt.secret=test-only-jwt-signing-key-that-is-at-least-32-characters"
    }
)
class PaymentApiIntegrationTest {

    private static final String PRODUCT_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1";
    private static final String WEBHOOK_SECRET = "test-only-sandbox-webhook-secret";
    private static final String BAYARCASH_SECRET = "test-only-bayarcash-api-secret";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_payment_test")
        .withUsername("ordering")
        .withPassword("ordering");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void verifiedSuccessIsAuthoritativeAndDuplicateWebhookHasNoSideEffects() throws Exception {
        int originalStock = stock();
        String ownerToken = registerCustomer();
        String otherToken = registerCustomer();
        try {
            String orderNumber = createOrder(ownerToken, 2);
            JsonNode payment = json(send(
                "POST", "/api/v1/orders/" + orderNumber + "/payments", ownerToken, "{}", null, 201
            ));
            String paymentId = payment.get("paymentId").asText();
            String transactionId = payment.get("providerTransactionId").asText();
            assertThat(payment.get("status").asText()).isEqualTo("PROCESSING");
            assertThat(payment.get("paymentUrl").asText()).contains("/payment/result?paymentId=");
            HttpResponse<String> duplicateInitiation = request(
                "POST", "/api/v1/orders/" + orderNumber + "/payments", ownerToken, "{}", null
            );
            assertThat(duplicateInitiation.statusCode()).isEqualTo(409);
            assertThat(duplicateInitiation.body()).contains("PAYMENT_ALREADY_EXISTS");

            JsonNode beforeWebhook = json(send(
                "GET", "/api/v1/payments/" + paymentId, ownerToken, null, null, 200
            ));
            assertThat(beforeWebhook.get("status").asText()).isEqualTo("PROCESSING");
            JsonNode pendingOrder = json(send(
                "GET", "/api/v1/orders/" + orderNumber, ownerToken, null, null, 200
            ));
            assertThat(pendingOrder.get("orderStatus").asText()).isEqualTo("PENDING_PAYMENT");
            assertThat(pendingOrder.get("paymentStatus").asText()).isEqualTo("PROCESSING");
            assertThat(request(
                "POST", "/api/v1/orders/" + orderNumber + "/cancel", ownerToken, "{}", null
            ).statusCode()).isEqualTo(409);
            assertThat(request(
                "GET", "/api/v1/payments/" + paymentId, otherToken, null, null
            ).statusCode()).isEqualTo(404);

            String eventId = "evt_" + UUID.randomUUID();
            String payload = event(eventId, "payment.succeeded", transactionId, payment.get("amount").asText());
            JsonNode processed = json(send(
                "POST", "/api/v1/webhooks/payments/sandbox", null, payload, signature(payload), 200
            ));
            assertThat(processed.get("duplicate").asBoolean()).isFalse();
            assertThat(processed.get("paymentStatus").asText()).isEqualTo("SUCCESS");
            assertThat(processed.get("orderStatus").asText()).isEqualTo("PAYMENT_CONFIRMED");

            JsonNode duplicate = json(send(
                "POST", "/api/v1/webhooks/payments/sandbox", null, payload, signature(payload), 200
            ));
            assertThat(duplicate.get("duplicate").asBoolean()).isTrue();
            assertThat(transactionCount(eventId)).isEqualTo(1);
            assertThat(historyCount(orderNumber)).isEqualTo(2);
            assertThat(stock()).isEqualTo(originalStock - 2);
        } finally {
            jdbcTemplate.update(
                "UPDATE inventory SET quantity = ?, version = version + 1 WHERE product_id = "
                    + "(SELECT id FROM products WHERE public_id = ?::uuid)",
                originalStock,
                PRODUCT_ID
            );
        }
    }

    @Test
    void failedWebhookCancelsOrderAndRestoresInventoryExactlyOnce() throws Exception {
        int originalStock = stock();
        String token = registerCustomer();
        String orderNumber = createOrder(token, 3);
        JsonNode payment = json(send(
            "POST", "/api/v1/orders/" + orderNumber + "/payments", token, "{}", null, 201
        ));
        assertThat(stock()).isEqualTo(originalStock - 3);

        String eventId = "evt_" + UUID.randomUUID();
        String payload = event(
            eventId,
            "payment.failed",
            payment.get("providerTransactionId").asText(),
            payment.get("amount").asText()
        );
        JsonNode failed = json(send(
            "POST", "/api/v1/webhooks/payments/sandbox", null, payload, signature(payload), 200
        ));
        assertThat(failed.get("paymentStatus").asText()).isEqualTo("FAILED");
        assertThat(failed.get("orderStatus").asText()).isEqualTo("CANCELLED");
        assertThat(stock()).isEqualTo(originalStock);

        JsonNode duplicate = json(send(
            "POST", "/api/v1/webhooks/payments/sandbox", null, payload, signature(payload), 200
        ));
        assertThat(duplicate.get("duplicate").asBoolean()).isTrue();
        assertThat(stock()).isEqualTo(originalStock);
        assertThat(historyCount(orderNumber)).isEqualTo(2);
    }

    @Test
    void invalidSignatureAndUnknownTransactionAreRejectedWithoutMutation() throws Exception {
        assertThat(request("POST", "/api/v1/orders/unknown/payments", null, "{}", null).statusCode())
            .isEqualTo(401);
        int originalStock = stock();
        String token = registerCustomer();
        String orderNumber = createOrder(token, 1);
        JsonNode payment = json(send(
            "POST", "/api/v1/orders/" + orderNumber + "/payments", token, "{}", null, 201
        ));
        String amount = payment.get("amount").asText();
        String transactionId = payment.get("providerTransactionId").asText();

        String invalidPayload = event("evt_invalid", "payment.succeeded", transactionId, amount);
        HttpResponse<String> invalid = request(
            "POST", "/api/v1/webhooks/payments/sandbox", null, invalidPayload, "00"
        );
        assertThat(invalid.statusCode()).isEqualTo(401);
        assertThat(invalid.body()).contains("INVALID_WEBHOOK_SIGNATURE");

        String unknownPayload = event("evt_unknown", "payment.succeeded", "txn_unknown", amount);
        HttpResponse<String> unknown = request(
            "POST", "/api/v1/webhooks/payments/sandbox", null, unknownPayload, signature(unknownPayload)
        );
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(unknown.body()).contains("PAYMENT_NOT_FOUND");

        String mismatched = event("evt_mismatch", "payment.succeeded", transactionId, "999.99");
        HttpResponse<String> amountMismatch = request(
            "POST", "/api/v1/webhooks/payments/sandbox", null, mismatched, signature(mismatched)
        );
        assertThat(amountMismatch.statusCode()).isEqualTo(409);
        assertThat(amountMismatch.body()).contains("PAYMENT_AMOUNT_MISMATCH");
        assertThat(transactionCount("evt_mismatch")).isZero();

        JsonNode unchanged = json(send(
            "GET", "/api/v1/payments/" + payment.get("paymentId").asText(), token, null, null, 200
        ));
        assertThat(unchanged.get("status").asText()).isEqualTo("PROCESSING");
        assertThat(stock()).isEqualTo(originalStock - 1);

        String cleanup = event("evt_cleanup", "payment.failed", transactionId, amount);
        send("POST", "/api/v1/webhooks/payments/sandbox", null, cleanup, signature(cleanup), 200);
        assertThat(stock()).isEqualTo(originalStock);
    }

    @Test
    void bayarcashFormCallbackResolvesPaymentIntentBySignedOrderNumber() throws Exception {
        int originalStock = stock();
        String token = registerCustomer();
        try {
            String orderNumber = createOrder(token, 1);
            JsonNode payment = json(send(
                "POST", "/api/v1/orders/" + orderNumber + "/payments", token, "{}", null, 201
            ));
            String paymentId = payment.get("paymentId").asText();
            jdbcTemplate.update(
                "UPDATE payments SET provider = ?, provider_transaction_id = ? WHERE public_id = ?::uuid",
                "bayarcash",
                "pi_integration_test",
                paymentId
            );

            Map<String, String> callback = bayarcashEvent(
                orderNumber,
                "trx_integration_test",
                payment.get("amount").asText(),
                "3"
            );
            callback.put("checksum", bayarcashSignature(callback));
            String payload = form(callback);

            JsonNode processed = json(sendForm(
                "/api/v1/webhooks/payments/bayarcash", payload, 200
            ));
            assertThat(processed.get("duplicate").asBoolean()).isFalse();
            assertThat(processed.get("paymentStatus").asText()).isEqualTo("SUCCESS");
            assertThat(processed.get("orderStatus").asText()).isEqualTo("PAYMENT_CONFIRMED");

            JsonNode duplicate = json(sendForm(
                "/api/v1/webhooks/payments/bayarcash", payload, 200
            ));
            assertThat(duplicate.get("duplicate").asBoolean()).isTrue();
            assertThat(transactionCount("bayarcash:trx_integration_test:3")).isEqualTo(1);
            assertThat(historyCount(orderNumber)).isEqualTo(2);
            assertThat(stock()).isEqualTo(originalStock - 1);
        } finally {
            jdbcTemplate.update(
                "UPDATE inventory SET quantity = ?, version = version + 1 WHERE product_id = "
                    + "(SELECT id FROM products WHERE public_id = ?::uuid)",
                originalStock,
                PRODUCT_ID
            );
        }
    }

    private String createOrder(String token, int quantity) throws Exception {
        send("POST", "/api/v1/cart/items", token, """
            {"productId":"%s","quantity":%d}
            """.formatted(PRODUCT_ID, quantity), null, 201);
        return json(send("POST", "/api/v1/orders", token, "{}", null, 201)).get("orderNumber").asText();
    }

    private String registerCustomer() throws Exception {
        String email = "payment-" + UUID.randomUUID() + "@example.com";
        JsonNode session = json(send("POST", "/api/v1/auth/register", null, """
            {"email":"%s","password":"correct-horse-battery","name":"Payment Customer"}
            """.formatted(email), null, 201));
        return session.get("accessToken").asText();
    }

    private int stock() {
        return jdbcTemplate.queryForObject(
            "SELECT i.quantity FROM inventory i JOIN products p ON p.id = i.product_id WHERE p.public_id = ?::uuid",
            Integer.class,
            PRODUCT_ID
        );
    }

    private int transactionCount(String eventId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM payment_transactions WHERE provider_event_id = ?",
            Integer.class,
            eventId
        );
    }

    private int historyCount(String orderNumber) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM order_status_history h JOIN orders o ON o.id = h.order_id WHERE o.order_number = ?",
            Integer.class,
            orderNumber
        );
    }

    private String event(String eventId, String eventType, String transactionId, String amount) {
        return """
            {"eventId":"%s","eventType":"%s","transactionId":"%s","amount":%s,"currency":"MYR"}
            """.formatted(eventId, eventType, transactionId, amount).trim();
    }

    private String signature(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private Map<String, String> bayarcashEvent(
        String orderNumber,
        String transactionId,
        String amount,
        String status
    ) {
        Map<String, String> callback = new LinkedHashMap<>();
        callback.put("record_type", "transaction");
        callback.put("transaction_id", transactionId);
        callback.put("exchange_reference_number", "EXREF-INTEGRATION");
        callback.put("exchange_transaction_id", "EXTRX-INTEGRATION");
        callback.put("order_number", orderNumber);
        callback.put("currency", "MYR");
        callback.put("amount", amount);
        callback.put("payer_name", "Payment Customer");
        callback.put("payer_email", "integration@example.com");
        callback.put("payer_bank_name", "Test Bank");
        callback.put("status", status);
        callback.put("status_description", "Success");
        callback.put("datetime", "2026-08-19 10:30:00");
        return callback;
    }

    private String bayarcashSignature(Map<String, String> callback) throws Exception {
        Map<String, String> sorted = new TreeMap<>(callback);
        sorted.remove("checksum");
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(BAYARCASH_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(
            String.join("|", sorted.values()).getBytes(StandardCharsets.UTF_8)
        ));
    }

    private String form(Map<String, String> values) {
        return values.entrySet().stream()
            .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    }

    private HttpResponse<String> sendForm(String path, String body, int expectedStatus) throws Exception {
        HttpResponse<String> response = request(
            "POST", path, null, body, null, "application/x-www-form-urlencoded"
        );
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expectedStatus);
        return response;
    }

    private HttpResponse<String> send(
        String method,
        String path,
        String token,
        String body,
        String signature,
        int expectedStatus
    ) throws Exception {
        HttpResponse<String> response = request(method, path, token, body, signature);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expectedStatus);
        return response;
    }

    private HttpResponse<String> request(
        String method,
        String path,
        String token,
        String body,
        String signature
    ) throws Exception {
        return request(method, path, token, body, signature, "application/json");
    }

    private HttpResponse<String> request(
        String method,
        String path,
        String token,
        String body,
        String signature,
        String contentType
    ) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            builder.header("Content-Type", contentType);
        }
        if (signature != null) {
            builder.header("X-Sandbox-Signature", signature);
        }
        builder.method(method, body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode json(HttpResponse<String> response) throws Exception {
        return objectMapper.readTree(response.body());
    }
}
