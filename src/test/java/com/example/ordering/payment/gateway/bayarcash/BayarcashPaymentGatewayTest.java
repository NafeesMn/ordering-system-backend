package com.example.ordering.payment.gateway.bayarcash;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.common.exception.PaymentWebhookException;
import com.example.ordering.payment.gateway.PaymentRequest;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import com.example.ordering.payment.gateway.WebhookOutcome;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

class BayarcashPaymentGatewayTest {

    private static final String SECRET = "test-only-bayarcash-api-secret";
    private static final String ENDPOINT =
        "https://api.console.bayarcash-sandbox.com/v3/payment-intents";

    private ObjectMapper objectMapper;
    private MockRestServiceServer server;
    private BayarcashPaymentGateway gateway;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        RestClient.Builder builder = RestClient.builder()
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer test-only-api-token")
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new BayarcashPaymentGateway(objectMapper, builder.build(), properties());
    }

    @Test
    void createsSignedPaymentIntentAndUsesProviderHostedUrl() {
        UUID paymentId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        server.expect(requestTo(ENDPOINT))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-only-api-token"))
            .andExpect(content().json("""
                {
                  "payment_channel": 1,
                  "portal_key": "test-only-portal-key",
                  "order_number": "ORD-20260819-ABC123",
                  "amount": "18.25",
                  "payer_name": "Payment Customer",
                  "payer_email": "customer@example.com",
                  "return_url": "http://localhost:5173/payment/result?paymentId=aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                  "callback_url": "https://merchant.example.test/api/v1/webhooks/payments/bayarcash",
                  "checksum": "71f4f91ff207ca071b0ac80c9ad99ccf3291fd3a17134cefca566a2cb60de126"
                }
                """))
            .andRespond(withSuccess("""
                {
                  "type": "payment_intent",
                  "id": "pi_MGWpzp",
                  "url": "https://console.bayarcash-sandbox.com/payment-intent/pi_MGWpzp"
                }
                """, MediaType.APPLICATION_JSON));

        PaymentSession session = gateway.createPayment(new PaymentRequest(
            paymentId,
            "ORD-20260819-ABC123",
            new BigDecimal("18.25"),
            "MYR",
            " Payment Customer ",
            " customer@example.com "
        ));

        assertThat(session.providerTransactionId()).isEqualTo("pi_MGWpzp");
        assertThat(session.paymentUrl())
            .isEqualTo("https://console.bayarcash-sandbox.com/payment-intent/pi_MGWpzp");
        server.verify();
    }

    @Test
    void rejectsUntrustedCheckoutHost() {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess("""
            {"id":"pi_valid","url":"https://attacker.example/payment-intent/pi_valid"}
            """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.createPayment(request()))
            .isInstanceOfSatisfying(PaymentGatewayException.class, exception -> {
                assertThat(exception.getCode()).isEqualTo("PAYMENT_GATEWAY_RESULT_UNKNOWN");
                assertThat(exception.getMessage()).doesNotContain("attacker.example");
            });
    }

    @Test
    void providerErrorDoesNotExposeResponseBody() {
        server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"message\":\"secret provider detail\"}"));

        assertThatThrownBy(() -> gateway.createPayment(request()))
            .isInstanceOfSatisfying(PaymentGatewayException.class, exception -> {
                assertThat(exception.getCode()).isEqualTo("PAYMENT_GATEWAY_REJECTED");
                assertThat(exception.getMessage())
                    .contains("HTTP 422")
                    .doesNotContain("secret provider detail");
            });
    }

    @Test
    void retryableProviderErrorPreservesAmbiguousPaymentState() {
        server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> gateway.createPayment(request()))
            .isInstanceOfSatisfying(PaymentGatewayException.class, exception ->
                assertThat(exception.getCode()).isEqualTo("PAYMENT_GATEWAY_RESULT_UNKNOWN")
            );
    }

    @Test
    void verifiesOfficialCallbackFieldOrderingAndRedactsPayerData() {
        Map<String, String> callback = callback("3");
        callback.put("checksum", "624062ea6e8fd6bad644606353082075fcfda1a7da6940d6fa8d28d196aae435");

        VerifiedWebhook verified = gateway.verifyWebhook(form(callback), Map.of());

        assertThat(verified.providerEventId()).isEqualTo("bayarcash:trx_abc123:3");
        assertThat(verified.providerTransactionId()).isEqualTo("trx_abc123");
        assertThat(verified.orderNumber()).isEqualTo("ORD-20260819-ABC123");
        assertThat(verified.outcome()).isEqualTo(WebhookOutcome.SUCCESS);
        assertThat(verified.amount()).isEqualByComparingTo("18.25");
        assertThat(verified.currency()).isEqualTo("MYR");
        assertThat(verified.auditPayload())
            .contains("trx_abc123", "ORD-20260819-ABC123")
            .doesNotContain("customer@example.com", "Payment Customer", "checksum");
    }

    @ParameterizedTest
    @CsvSource({
        "0,IGNORED",
        "1,IGNORED",
        "2,IGNORED",
        "3,SUCCESS",
        "4,CANCELLED"
    })
    void mapsEveryDocumentedTransactionStatus(String status, WebhookOutcome expected) {
        Map<String, String> callback = callback(status);
        callback.put("checksum", sign(callback));

        assertThat(gateway.verifyWebhook(form(callback), Map.of()).outcome()).isEqualTo(expected);
    }

    @Test
    void acceptsJsonCallbackForDocumentationCompatibility() {
        Map<String, String> callback = callback("1");
        callback.put("checksum", sign(callback));

        VerifiedWebhook verified = gateway.verifyWebhook(
            objectMapper.writeValueAsString(callback),
            Map.of()
        );

        assertThat(verified.outcome()).isEqualTo(WebhookOutcome.IGNORED);
        assertThat(verified.eventType()).isEqualTo("bayarcash.transaction.pending");
    }

    @Test
    void rejectsInvalidChecksumBeforeUsingCallbackFields() {
        Map<String, String> callback = callback("3");
        callback.put("checksum", "00");

        assertThatThrownBy(() -> gateway.verifyWebhook(form(callback), Map.of()))
            .isInstanceOfSatisfying(PaymentWebhookException.class, exception ->
                assertThat(exception.getCode()).isEqualTo("INVALID_WEBHOOK_SIGNATURE")
            );
    }

    @Test
    void rejectsUnsupportedCurrencyBeforeCallingProvider() {
        PaymentRequest request = new PaymentRequest(
            UUID.randomUUID(), "ORD-1", new BigDecimal("10.00"), "USD", "Customer", "c@example.com"
        );

        assertThatThrownBy(() -> gateway.createPayment(request))
            .isInstanceOfSatisfying(PaymentGatewayException.class, exception ->
                assertThat(exception.getCode()).isEqualTo("PAYMENT_GATEWAY_REQUEST_INVALID")
            );
        server.verify();
    }

    private PaymentRequest request() {
        return new PaymentRequest(
            UUID.randomUUID(),
            "ORD-20260819-ABC123",
            new BigDecimal("18.25"),
            "MYR",
            "Payment Customer",
            "customer@example.com"
        );
    }

    private BayarcashProperties properties() {
        return new BayarcashProperties(
            true,
            URI.create("https://api.console.bayarcash-sandbox.com/v3"),
            "test-only-api-token",
            SECRET,
            "test-only-portal-key",
            1,
            URI.create("http://localhost:5173/payment/result"),
            URI.create("https://merchant.example.test/api/v1/webhooks/payments/bayarcash"),
            "console.bayarcash-sandbox.com",
            Duration.ofSeconds(1),
            Duration.ofSeconds(2)
        );
    }

    private Map<String, String> callback(String status) {
        Map<String, String> callback = new LinkedHashMap<>();
        callback.put("record_type", "transaction");
        callback.put("transaction_id", "trx_abc123");
        callback.put("exchange_reference_number", "EXREF123");
        callback.put("exchange_transaction_id", "EXTRX456");
        callback.put("order_number", "ORD-20260819-ABC123");
        callback.put("currency", "MYR");
        callback.put("amount", "18.25");
        callback.put("payer_name", "Payment Customer");
        callback.put("payer_email", "customer@example.com");
        callback.put("payer_bank_name", "Test Bank");
        callback.put("status", status);
        callback.put("status_description", "Success");
        callback.put("datetime", "2026-08-19 10:30:00");
        return callback;
    }

    private String sign(Map<String, String> callback) {
        Map<String, String> signed = new TreeMap<>(callback);
        signed.remove("checksum");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(
                String.join("|", signed.values()).getBytes(StandardCharsets.UTF_8)
            ));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String form(Map<String, String> callback) {
        return callback.entrySet().stream()
            .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
            .collect(Collectors.joining("&"));
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
