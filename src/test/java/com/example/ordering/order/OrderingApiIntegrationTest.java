package com.example.ordering.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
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
class OrderingApiIntegrationTest {

    private static final String PRODUCT_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_flow_test")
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
    void customerCanManageCartCheckoutAndReadImmutableOrderSnapshot() throws Exception {
        String token = registerCustomer();

        JsonNode added = json(send("POST", "/api/v1/cart/items", token, """
            {"productId":"%s","quantity":2}
            """.formatted(PRODUCT_ID), 201));
        String itemId = added.get("items").get(0).get("itemId").asText();
        assertThat(added.get("subtotal").decimalValue()).isEqualByComparingTo("25.00");

        JsonNode updated = json(send("PUT", "/api/v1/cart/items/" + itemId, token, """
            {"quantity":3}
            """, 200));
        assertThat(updated.get("itemCount").asInt()).isEqualTo(3);
        assertThat(updated.get("subtotal").decimalValue()).isEqualByComparingTo("37.50");

        JsonNode created = json(send("POST", "/api/v1/orders", token, "{}", 201));
        String orderNumber = created.get("orderNumber").asText();
        assertThat(orderNumber).matches("ORD-\\d{8}-[A-Z2-9]{8}");
        assertThat(created.get("subtotal").decimalValue()).isEqualByComparingTo("37.50");
        assertThat(created.get("tax").decimalValue()).isEqualByComparingTo("2.25");
        assertThat(created.get("deliveryFee").decimalValue()).isEqualByComparingTo("5.00");
        assertThat(created.get("totalAmount").decimalValue()).isEqualByComparingTo("44.75");
        assertThat(created.get("orderStatus").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(created.get("statusHistory").size()).isEqualTo(1);

        JsonNode emptiedCart = json(send("GET", "/api/v1/cart", token, null, 200));
        assertThat(emptiedCart.get("items").isEmpty()).isTrue();

        JsonNode history = json(send("GET", "/api/v1/orders?page=0&size=10", token, null, 200));
        assertThat(history.get("content").toString()).contains(orderNumber);

        try {
            jdbcTemplate.update("UPDATE products SET price = 19.99 WHERE public_id = ?::uuid", PRODUCT_ID);
            JsonNode detail = json(send("GET", "/api/v1/orders/" + orderNumber, token, null, 200));
            assertThat(detail.get("items").get(0).get("productName").asText()).isEqualTo("Flat White");
            assertThat(detail.get("items").get(0).get("unitPrice").decimalValue()).isEqualByComparingTo("12.50");
            assertThat(detail.get("items").get(0).get("subtotal").decimalValue()).isEqualByComparingTo("37.50");
            assertThat(detail.get("totalAmount").decimalValue()).isEqualByComparingTo("44.75");
        } finally {
            jdbcTemplate.update("UPDATE products SET price = 12.50 WHERE public_id = ?::uuid", PRODUCT_ID);
        }
    }

    @Test
    void ownershipAndCancellationRulesAreEnforced() throws Exception {
        String ownerToken = registerCustomer();
        String otherToken = registerCustomer();
        JsonNode cart = json(send("POST", "/api/v1/cart/items", ownerToken, """
            {"productId":"%s","quantity":1}
            """.formatted(PRODUCT_ID), 201));
        String itemId = cart.get("items").get(0).get("itemId").asText();

        HttpResponse<String> foreignItem = request("DELETE", "/api/v1/cart/items/" + itemId, otherToken, null);
        assertThat(foreignItem.statusCode()).isEqualTo(404);
        assertThat(foreignItem.body()).contains("CART_NOT_FOUND");

        JsonNode order = json(send("POST", "/api/v1/orders", ownerToken, "{}", 201));
        String orderNumber = order.get("orderNumber").asText();
        assertThat(request("GET", "/api/v1/orders/" + orderNumber, otherToken, null).statusCode()).isEqualTo(404);

        JsonNode cancelled = json(send("POST", "/api/v1/orders/" + orderNumber + "/cancel", ownerToken, "{}", 200));
        assertThat(cancelled.get("orderStatus").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("paymentStatus").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancellable").asBoolean()).isFalse();
        assertThat(cancelled.get("statusHistory").size()).isEqualTo(2);

        HttpResponse<String> repeatedCancel = request(
            "POST", "/api/v1/orders/" + orderNumber + "/cancel", ownerToken, "{}"
        );
        assertThat(repeatedCancel.statusCode()).isEqualTo(409);
        assertThat(repeatedCancel.body()).contains("INVALID_ORDER_STATE");
    }

    @Test
    void authenticationValidationAndEmptyCheckoutAreRejected() throws Exception {
        assertThat(request("GET", "/api/v1/cart", null, null).statusCode()).isEqualTo(401);
        String token = registerCustomer();

        HttpResponse<String> invalidQuantity = request("POST", "/api/v1/cart/items", token, """
            {"productId":"%s","quantity":0}
            """.formatted(PRODUCT_ID));
        assertThat(invalidQuantity.statusCode()).isEqualTo(400);
        assertThat(invalidQuantity.body()).contains("VALIDATION_ERROR");

        HttpResponse<String> emptyCheckout = request("POST", "/api/v1/orders", token, "{}");
        assertThat(emptyCheckout.statusCode()).isEqualTo(409);
        assertThat(emptyCheckout.body()).contains("EMPTY_CART");
    }

    private String registerCustomer() throws Exception {
        String email = "order-" + UUID.randomUUID() + "@example.com";
        JsonNode session = json(send("POST", "/api/v1/auth/register", null, """
            {"email":"%s","password":"correct-horse-battery","name":"Order Customer"}
            """.formatted(email), 201));
        return session.get("accessToken").asText();
    }

    private HttpResponse<String> send(String method, String path, String token, String body, int expectedStatus)
        throws Exception {
        HttpResponse<String> response = request(method, path, token, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expectedStatus);
        return response;
    }

    private HttpResponse<String> request(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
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
