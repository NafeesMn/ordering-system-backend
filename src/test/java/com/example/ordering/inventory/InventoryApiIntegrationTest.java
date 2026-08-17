package com.example.ordering.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.repository.InventoryRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
class InventoryApiIntegrationTest {

    private static final UUID FLAT_WHITE_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final UUID COLD_BREW_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_inventory_test")
        .withUsername("ordering")
        .withPassword("ordering");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void availableStockIsDeductedAndValidCancellationRestoresItExactlyOnce() throws Exception {
        String adminToken = login("admin@example.com", "password");
        String customerToken = registerCustomer();
        JsonNode original = inventory(adminToken, FLAT_WHITE_ID);

        try {
            replaceInventory(adminToken, FLAT_WHITE_ID, 10, original.get("version").asLong(), 200);
            addToCart(customerToken, FLAT_WHITE_ID, 3);
            JsonNode order = json(send("POST", "/api/v1/orders", customerToken, "{}", 201));

            assertThat(inventory(adminToken, FLAT_WHITE_ID).get("quantity").asInt()).isEqualTo(7);
            String orderNumber = order.get("orderNumber").asText();
            JsonNode cancelled = json(send(
                "POST", "/api/v1/orders/" + orderNumber + "/cancel", customerToken, "{}", 200
            ));
            assertThat(cancelled.get("orderStatus").asText()).isEqualTo("CANCELLED");
            assertThat(inventory(adminToken, FLAT_WHITE_ID).get("quantity").asInt()).isEqualTo(10);

            HttpResponse<String> repeated = request(
                "POST", "/api/v1/orders/" + orderNumber + "/cancel", customerToken, "{}"
            );
            assertThat(repeated.statusCode()).isEqualTo(409);
            assertThat(inventory(adminToken, FLAT_WHITE_ID).get("quantity").asInt()).isEqualTo(10);
        } finally {
            restoreInventory(adminToken, FLAT_WHITE_ID, original.get("quantity").asInt());
        }
    }

    @Test
    void insufficientAndZeroStockRollbackOrderCreationAndPreserveTheCart() throws Exception {
        String adminToken = login("admin@example.com", "password");
        JsonNode original = inventory(adminToken, FLAT_WHITE_ID);

        try {
            replaceInventory(adminToken, FLAT_WHITE_ID, 1, original.get("version").asLong(), 200);
            String insufficientCustomer = registerCustomer();
            addToCart(insufficientCustomer, FLAT_WHITE_ID, 2);
            HttpResponse<String> insufficient = request("POST", "/api/v1/orders", insufficientCustomer, "{}");
            assertThat(insufficient.statusCode()).isEqualTo(409);
            assertThat(insufficient.body()).contains("INSUFFICIENT_INVENTORY");
            assertThat(json(send("GET", "/api/v1/cart", insufficientCustomer, null, 200))
                .get("itemCount").asInt()).isEqualTo(2);
            assertThat(json(send("GET", "/api/v1/orders", insufficientCustomer, null, 200))
                .get("totalElements").asInt()).isZero();

            JsonNode current = inventory(adminToken, FLAT_WHITE_ID);
            replaceInventory(adminToken, FLAT_WHITE_ID, 0, current.get("version").asLong(), 200);
            String zeroCustomer = registerCustomer();
            addToCart(zeroCustomer, FLAT_WHITE_ID, 1);
            HttpResponse<String> zero = request("POST", "/api/v1/orders", zeroCustomer, "{}");
            assertThat(zero.statusCode()).isEqualTo(409);
            assertThat(zero.body()).contains("INSUFFICIENT_INVENTORY");
            assertThat(inventory(adminToken, FLAT_WHITE_ID).get("quantity").asInt()).isZero();
        } finally {
            restoreInventory(adminToken, FLAT_WHITE_ID, original.get("quantity").asInt());
        }
    }

    @Test
    void inventoryAdministrationRequiresAdminAndRejectsStaleVersions() throws Exception {
        String adminToken = login("admin@example.com", "password");
        String customerToken = registerCustomer();
        assertThat(request("GET", "/api/v1/admin/inventory", customerToken, null).statusCode()).isEqualTo(403);

        JsonNode original = inventory(adminToken, FLAT_WHITE_ID);
        int replacement = original.get("quantity").asInt() + 1;
        JsonNode updated = json(replaceInventory(
            adminToken, FLAT_WHITE_ID, replacement, original.get("version").asLong(), 200
        ));
        try {
            assertThat(updated.get("quantity").asInt()).isEqualTo(replacement);
            assertThat(updated.get("version").asLong()).isEqualTo(original.get("version").asLong() + 1);

            HttpResponse<String> stale = replaceInventory(
                adminToken, FLAT_WHITE_ID, replacement + 1, original.get("version").asLong(), 409
            );
            assertThat(stale.body()).contains("INVENTORY_CONFLICT");
            assertThat(inventory(adminToken, FLAT_WHITE_ID).get("quantity").asInt()).isEqualTo(replacement);
        } finally {
            restoreInventory(adminToken, FLAT_WHITE_ID, original.get("quantity").asInt());
        }
    }

    @Test
    void optimisticVersionAllowsOnlyOneOfTwoConcurrentStockWrites() throws Exception {
        String adminToken = login("admin@example.com", "password");
        JsonNode original = inventory(adminToken, COLD_BREW_ID);
        replaceInventory(adminToken, COLD_BREW_ID, 10, original.get("version").asLong(), 200);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CyclicBarrier bothLoaded = new CyclicBarrier(2);
        try {
            Future<String> first = executor.submit(() -> concurrentDeduction(bothLoaded));
            Future<String> second = executor.submit(() -> concurrentDeduction(bothLoaded));
            List<String> outcomes = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertThat(outcomes).containsExactlyInAnyOrder("SUCCESS", "OPTIMISTIC_CONFLICT");
            assertThat(inventory(adminToken, COLD_BREW_ID).get("quantity").asInt()).isEqualTo(9);
        } finally {
            executor.shutdownNow();
            restoreInventory(adminToken, COLD_BREW_ID, original.get("quantity").asInt());
        }
    }

    private String concurrentDeduction(CyclicBarrier bothLoaded) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        try {
            transaction.executeWithoutResult(status -> {
                Inventory inventory = inventoryRepository.findDetailedForProduct(COLD_BREW_ID).orElseThrow();
                try {
                    bothLoaded.await(5, TimeUnit.SECONDS);
                } catch (Exception exception) {
                    throw new IllegalStateException("Concurrent test did not synchronize", exception);
                }
                inventory.deduct(1);
                inventoryRepository.flush();
            });
            return "SUCCESS";
        } catch (RuntimeException exception) {
            if (hasOptimisticCause(exception)) {
                return "OPTIMISTIC_CONFLICT";
            }
            throw exception;
        }
    }

    private boolean hasOptimisticCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof OptimisticLockingFailureException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void addToCart(String token, UUID productId, int quantity) throws Exception {
        send("POST", "/api/v1/cart/items", token, """
            {"productId":"%s","quantity":%d}
            """.formatted(productId, quantity), 201);
    }

    private JsonNode inventory(String adminToken, UUID productId) throws Exception {
        JsonNode content = json(send("GET", "/api/v1/admin/inventory?size=100", adminToken, null, 200))
            .get("content");
        for (JsonNode item : content) {
            if (item.get("productId").asText().equals(productId.toString())) {
                return item;
            }
        }
        throw new AssertionError("Inventory response did not contain product " + productId);
    }

    private HttpResponse<String> replaceInventory(
        String token,
        UUID productId,
        int quantity,
        long version,
        int expectedStatus
    ) throws Exception {
        return send("PUT", "/api/v1/admin/inventory/" + productId, token, """
            {"quantity":%d,"version":%d}
            """.formatted(quantity, version), expectedStatus);
    }

    private void restoreInventory(String token, UUID productId, int quantity) throws Exception {
        JsonNode current = inventory(token, productId);
        replaceInventory(token, productId, quantity, current.get("version").asLong(), 200);
    }

    private String registerCustomer() throws Exception {
        String email = "inventory-" + UUID.randomUUID() + "@example.com";
        JsonNode session = json(send("POST", "/api/v1/auth/register", null, """
            {"email":"%s","password":"correct-horse-battery","name":"Inventory Customer"}
            """.formatted(email), 201));
        return session.get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        JsonNode session = json(send("POST", "/api/v1/auth/login", null, """
            {"email":"%s","password":"%s"}
            """.formatted(email, password), 200));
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
