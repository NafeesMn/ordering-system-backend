package com.example.ordering.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/demo",
        "app.security.jwt.secret=test-only-jwt-signing-key-that-is-at-least-32-characters"
    }
)
class ProductApiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_test")
        .withUsername("ordering")
        .withPassword("ordering");

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void flywayMigratesPostgresAndCatalogApiReturnsSeededProducts() throws Exception {
        HttpResponse<String> response = get("/api/v1/products?search=flat");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Flat White");
        assertThat(response.body()).contains("12.50");
        assertThat(response.body()).contains("availableQuantity");
        assertThat(response.body()).doesNotContain("\"id\":");
    }

    @Test
    void unknownProductUsesStableErrorEnvelope() throws Exception {
        HttpResponse<String> response = get("/api/v1/products/99999999-9999-9999-9999-999999999999");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("PRODUCT_NOT_FOUND");
        assertThat(response.body()).contains("/api/v1/products/99999999-9999-9999-9999-999999999999");
        assertThat(response.body()).doesNotContain("stackTrace");
    }

    @Test
    void malformedProductIdentifierUsesStableClientErrorEnvelope() throws Exception {
        HttpResponse<String> response = get("/api/v1/products/not-a-uuid");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("INVALID_REQUEST");
        assertThat(response.body()).contains("Invalid value for parameter 'productId'");
        assertThat(response.body()).doesNotContain("stackTrace");
    }

    @Test
    void healthAndOpenApiEndpointsAreAvailable() throws Exception {
        assertThat(get("/api/v1/health").statusCode()).isEqualTo(200);
        HttpResponse<String> openApi = get("/v3/api-docs");
        assertThat(openApi.statusCode()).isEqualTo(200);
        assertThat(openApi.body()).contains("Ordering System API");
        assertThat(openApi.body()).contains("/api/v1/products");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return httpClient.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }
}
