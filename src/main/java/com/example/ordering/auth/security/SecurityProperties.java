package com.example.ordering.auth.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(Jwt jwt, RefreshToken refreshToken) {

    public record Jwt(
        String issuer,
        Duration accessTokenTtl,
        String secret,
        boolean allowEphemeralSecret
    ) {
    }

    public record RefreshToken(Duration ttl, String cookieName, boolean cookieSecure) {
    }
}
