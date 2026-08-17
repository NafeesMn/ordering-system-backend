package com.example.ordering.auth;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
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
class AuthApiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("ordering_auth_test")
        .withUsername("ordering")
        .withPassword("ordering");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    void registerThenLoginAndAccessProtectedProfile() throws Exception {
        String email = "new-" + UUID.randomUUID() + "@example.com";
        HttpClient registeringClient = cookieClient();
        HttpResponse<String> registration = post(registeringClient, "/api/v1/auth/register", """
            {"email":"%s","password":"correct-horse-battery","name":"New Customer"}
            """.formatted(email), null);

        assertThat(registration.statusCode()).isEqualTo(201);
        assertRefreshCookieIsProtected(registration);
        String registrationToken = accessToken(registration);
        assertThat(get(registeringClient, "/api/v1/auth/me", registrationToken).statusCode()).isEqualTo(200);

        HttpResponse<String> login = post(cookieClient(), "/api/v1/auth/login", """
            {"email":"%s","password":"correct-horse-battery"}
            """.formatted(email), null);
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.body()).contains("ROLE_CUSTOMER").doesNotContain("refreshToken");
        assertThat(get(cookieClient(), "/api/v1/auth/me", accessToken(login)).body()).contains(email);
    }

    @Test
    void rejectsInvalidCredentialsAndInvalidOrExpiredAccessTokens() throws Exception {
        HttpResponse<String> invalidCredentials = post(cookieClient(), "/api/v1/auth/login", """
            {"email":"customer@example.com","password":"not-the-password"}
            """, null);
        assertThat(invalidCredentials.statusCode()).isEqualTo(401);
        assertThat(invalidCredentials.body()).contains("INVALID_CREDENTIALS");

        HttpResponse<String> invalidJwt = get(cookieClient(), "/api/v1/auth/me", "not.a.valid-token");
        assertThat(invalidJwt.statusCode()).isEqualTo(401);
        assertThat(invalidJwt.body()).contains("AUTHENTICATION_REQUIRED");

        HttpResponse<String> expiredJwt = get(cookieClient(), "/api/v1/auth/me", expiredAccessToken());
        assertThat(expiredJwt.statusCode()).isEqualTo(401);
        assertThat(expiredJwt.body()).contains("AUTHENTICATION_REQUIRED");
    }

    @Test
    void refreshRotatesTokenAndLogoutRevokesTheReplacement() throws Exception {
        HttpClient client = cookieClient();
        HttpResponse<String> login = login(client, "customer@example.com");
        String originalCookie = refreshCookieHeader(login);

        HttpResponse<String> refresh = post(client, "/api/v1/auth/refresh", "{}", null);
        assertThat(refresh.statusCode()).isEqualTo(200);
        assertThat(accessToken(refresh)).isNotEqualTo(accessToken(login));
        String rotatedCookie = refreshCookieHeader(refresh);
        assertThat(rotatedCookie).isNotEqualTo(originalCookie);

        HttpResponse<String> replay = post(cookieClient(), "/api/v1/auth/refresh", "{}", originalCookie);
        assertThat(replay.statusCode()).isEqualTo(401);
        assertThat(replay.body()).contains("INVALID_REFRESH_TOKEN");

        HttpResponse<String> logout = post(cookieClient(), "/api/v1/auth/logout", "{}", rotatedCookie);
        assertThat(logout.statusCode()).isEqualTo(204);
        HttpResponse<String> afterLogout = post(cookieClient(), "/api/v1/auth/refresh", "{}", rotatedCookie);
        assertThat(afterLogout.statusCode()).isEqualTo(401);
    }

    @Test
    void customerCannotAccessAdminApiButAdminCan() throws Exception {
        HttpResponse<String> customerLogin = login(cookieClient(), "customer@example.com");
        HttpResponse<String> customerAccess = get(
            cookieClient(),
            "/api/v1/admin/inventory",
            accessToken(customerLogin)
        );
        assertThat(customerAccess.statusCode()).isEqualTo(403);
        assertThat(customerAccess.body()).contains("ACCESS_DENIED");

        HttpResponse<String> adminLogin = login(cookieClient(), "admin@example.com");
        HttpResponse<String> adminAccess = get(cookieClient(), "/api/v1/admin/inventory", accessToken(adminLogin));
        assertThat(adminAccess.statusCode()).isEqualTo(200);
        assertThat(adminAccess.body()).contains("quantity");
    }

    private HttpResponse<String> login(HttpClient client, String email) throws Exception {
        HttpResponse<String> response = post(client, "/api/v1/auth/login", """
            {"email":"%s","password":"password"}
            """.formatted(email), null);
        assertThat(response.statusCode()).isEqualTo(200);
        return response;
    }

    private HttpClient cookieClient() {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        return HttpClient.newBuilder().cookieHandler(cookies).build();
    }

    private HttpResponse<String> post(HttpClient client, String path, String body, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) {
            request.header(HttpHeaders.COOKIE, cookie);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(HttpClient client, String path, String accessToken) throws Exception {
        return client.send(
            HttpRequest.newBuilder(uri(path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString()
        );
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private String accessToken(HttpResponse<String> response) throws Exception {
        JsonNode json = objectMapper.readTree(response.body());
        return json.get("accessToken").asText();
    }

    private String refreshCookieHeader(HttpResponse<String> response) {
        String setCookie = response.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
        return setCookie.substring(0, setCookie.indexOf(';'));
    }

    private void assertRefreshCookieIsProtected(HttpResponse<String> response) {
        String cookie = response.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
        assertThat(cookie).contains("ordering_refresh=").contains("HttpOnly").contains("SameSite=Strict");
    }

    private String expiredAccessToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("ordering-system")
            .subject("20000000-0000-0000-0000-000000000001")
            .issuedAt(now.minusSeconds(120))
            .expiresAt(now.minusSeconds(60))
            .claim("roles", List.of("ROLE_CUSTOMER"))
            .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
            JwsHeader.with(MacAlgorithm.HS256).build(),
            claims
        )).getTokenValue();
    }
}
