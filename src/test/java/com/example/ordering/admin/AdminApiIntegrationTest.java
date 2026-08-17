package com.example.ordering.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ordering.common.metrics.BusinessMetrics;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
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
class AdminApiIntegrationTest {

    private static final String PRODUCT_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1";
    private static final String WEBHOOK_SECRET = "test-only-sandbox-webhook-secret";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_admin_test")
        .withUsername("ordering")
        .withPassword("ordering");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BusinessMetrics businessMetrics;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void administrationEndpointsRejectCustomers() throws Exception {
        String customer = registerCustomer();
        for (String path : new String[] {
            "/api/v1/admin/dashboard", "/api/v1/admin/categories", "/api/v1/admin/products", "/api/v1/admin/orders"
        }) {
            assertThat(request("GET", path, customer, null, null).statusCode()).as(path).isEqualTo(403);
        }
        assertThat(request("GET", "/api/v1/admin/dashboard", null, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void observabilityExposesPublicHealthButProtectsMetricsAndPropagatesCorrelationIds() throws Exception {
        HttpRequest healthRequest = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
            .header("X-Correlation-ID", "phase7-observability-test")
            .GET()
            .build();
        HttpResponse<String> health = httpClient.send(healthRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.headers().firstValue("X-Correlation-ID")).contains("phase7-observability-test");
        assertThat(health.body()).contains("\"status\":\"UP\"").doesNotContain("components");

        String customer = registerCustomer();
        String admin = login("admin@example.com", "password");
        assertThat(request("GET", "/actuator/metrics", null, null, null).statusCode()).isEqualTo(401);
        assertThat(request("GET", "/actuator/metrics", customer, null, null).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/actuator/metrics", admin, null, null, 200).body())
            .contains("orders_created_total", "payments_success_total", "payments_failed_total");
        businessMetrics.orderCreated();
        businessMetrics.paymentSucceeded();
        businessMetrics.paymentFailed();
        assertThat(prometheus(admin).body())
            .contains("# TYPE orders_total counter", "payments_success_total", "payments_failed_total");
        assertThat(request("GET", "/actuator/env", admin, null, null).statusCode()).isEqualTo(403);
    }

    @Test
    void administratorCanManageCategoriesProductsPricesAndVisibility() throws Exception {
        String admin = login("admin@example.com", "password");
        String categoryName = "Seasonal " + UUID.randomUUID().toString().substring(0, 8);
        JsonNode category = json(send("POST", "/api/v1/admin/categories", admin, """
            {"name":"%s","description":"Limited menu"}
            """.formatted(categoryName), null, 201));
        String categoryId = category.get("categoryId").asText();

        JsonNode product = json(send("POST", "/api/v1/admin/products", admin, """
            {"categoryId":"%s","name":"Seasonal Tart","description":"Citrus tart","price":18.50,
             "imageUrl":null,"initialQuantity":7}
            """.formatted(categoryId), null, 201));
        String productId = product.get("productId").asText();
        assertThat(product.get("quantity").asInt()).isEqualTo(7);

        JsonNode updated = json(send("PUT", "/api/v1/admin/products/" + productId, admin, """
            {"categoryId":"%s","name":"Seasonal Tart","description":"Bright citrus tart","price":19.75,
             "imageUrl":null}
            """.formatted(categoryId), null, 200));
        assertThat(updated.get("price").decimalValue()).isEqualByComparingTo("19.75");
        assertThat(json(send("GET", "/api/v1/products/" + productId, null, null, null, 200))
            .get("price").decimalValue()).isEqualByComparingTo("19.75");

        send("PATCH", "/api/v1/admin/products/" + productId + "/status", admin,
            "{\"status\":\"INACTIVE\"}", null, 200);
        assertThat(request("GET", "/api/v1/products/" + productId, null, null, null).statusCode()).isEqualTo(404);
        JsonNode adminProducts = json(send(
            "GET", "/api/v1/admin/products?search=Seasonal+Tart&status=INACTIVE", admin, null, null, 200
        ));
        assertThat(adminProducts.get("totalElements").asInt()).isEqualTo(1);

        send("PATCH", "/api/v1/admin/categories/" + categoryId + "/status", admin,
            "{\"status\":\"INACTIVE\"}", null, 200);
        JsonNode inactiveCategories = json(send(
            "GET", "/api/v1/admin/categories?search=" + categoryName.replace(" ", "+") + "&status=INACTIVE",
            admin, null, null, 200
        ));
        assertThat(inactiveCategories.get("totalElements").asInt()).isEqualTo(1);
    }

    @Test
    void paidOrderAdvancesOnlyThroughValidFulfillmentChainAndFeedsDashboard() throws Exception {
        String admin = login("admin@example.com", "password");
        String customer = registerCustomer();
        send("POST", "/api/v1/cart/items", customer,
            "{\"productId\":\"" + PRODUCT_ID + "\",\"quantity\":2}", null, 201);
        String orderNumber = json(send("POST", "/api/v1/orders", customer, "{}", null, 201))
            .get("orderNumber").asText();
        JsonNode payment = json(send(
            "POST", "/api/v1/orders/" + orderNumber + "/payments", customer, "{}", null, 201
        ));
        String payload = """
            {"eventId":"evt_%s","eventType":"payment.succeeded","transactionId":"%s","amount":%s,"currency":"MYR"}
            """.formatted(UUID.randomUUID(), payment.get("providerTransactionId").asText(), payment.get("amount").asText()).trim();
        send("POST", "/api/v1/webhooks/payments/sandbox", null, payload, signature(payload), 200);

        assertThat(request(
            "PATCH", "/api/v1/admin/orders/" + orderNumber + "/status", customer,
            "{\"status\":\"PREPARING\"}", null
        ).statusCode()).isEqualTo(403);
        HttpResponse<String> skipped = request(
            "PATCH", "/api/v1/admin/orders/" + orderNumber + "/status", admin,
            "{\"status\":\"READY\"}", null
        );
        assertThat(skipped.statusCode()).isEqualTo(409);
        assertThat(skipped.body()).contains("INVALID_ORDER_STATE");

        for (String status : new String[] {"PREPARING", "READY", "COMPLETED"}) {
            JsonNode order = json(send(
                "PATCH", "/api/v1/admin/orders/" + orderNumber + "/status", admin,
                "{\"status\":\"" + status + "\"}", null, 200
            ));
            assertThat(order.get("orderStatus").asText()).isEqualTo(status);
        }
        JsonNode detail = json(send("GET", "/api/v1/admin/orders/" + orderNumber, admin, null, null, 200));
        assertThat(detail.get("history").size()).isEqualTo(5);
        assertThat(detail.get("nextStatus").isNull()).isTrue();

        JsonNode dashboard = json(send("GET", "/api/v1/admin/dashboard", admin, null, null, 200));
        assertThat(dashboard.get("totalOrders").asLong()).isPositive();
        assertThat(dashboard.get("completedOrders").asLong()).isPositive();
        assertThat(dashboard.get("revenue").decimalValue()).isGreaterThanOrEqualTo(payment.get("amount").decimalValue());
        assertThat(dashboard.get("recentOrders").toString()).contains(orderNumber);
        assertThat(dashboard.get("topSellingProducts").toString()).contains("Flat White");
        JsonNode orderMetric = json(send(
            "GET", "/actuator/metrics/orders_created_total", admin, null, null, 200
        ));
        assertThat(orderMetric.get("measurements").get(0).get("value").asDouble()).isGreaterThanOrEqualTo(1.0);
    }

    private String registerCustomer() throws Exception {
        JsonNode session = json(send("POST", "/api/v1/auth/register", null, """
            {"email":"admin-test-%s@example.com","password":"correct-horse-battery","name":"Admin Test Customer"}
            """.formatted(UUID.randomUUID()), null, 201));
        return session.get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        return json(send("POST", "/api/v1/auth/login", null, """
            {"email":"%s","password":"%s"}
            """.formatted(email, password), null, 200)).get("accessToken").asText();
    }

    private String signature(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private HttpResponse<String> send(
        String method, String path, String token, String body, String signature, int expectedStatus
    ) throws Exception {
        HttpResponse<String> response = request(method, path, token, body, signature);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expectedStatus);
        return response;
    }

    private HttpResponse<String> request(String method, String path, String token, String body, String signature)
        throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/json");
        if (token != null) builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        if (signature != null) builder.header("X-Sandbox-Signature", signature);
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> prometheus(String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/prometheus"))
            .header("Accept", "text/plain")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .GET()
            .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response;
    }

    private JsonNode json(HttpResponse<String> response) throws Exception {
        return objectMapper.readTree(response.body());
    }
}
