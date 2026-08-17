package com.example.ordering.auth.controller;

import com.example.ordering.auth.dto.AuthResponse;
import com.example.ordering.auth.dto.AuthUserResponse;
import com.example.ordering.auth.dto.LoginRequest;
import com.example.ordering.auth.dto.RegisterRequest;
import com.example.ordering.auth.security.SecurityProperties;
import com.example.ordering.auth.service.AuthService;
import com.example.ordering.auth.service.IssuedSession;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final SecurityProperties securityProperties;

    public AuthController(AuthService authService, SecurityProperties securityProperties) {
        this.authService = authService;
        this.securityProperties = securityProperties;
    }

    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(
        @Valid @RequestBody RegisterRequest request,
        HttpServletResponse response
    ) {
        IssuedSession session = authService.register(request);
        setRefreshCookie(response, session.refreshToken());
        return ResponseEntity.status(HttpStatus.CREATED).body(session.response());
    }

    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        IssuedSession session = authService.login(request);
        setRefreshCookie(response, session.refreshToken());
        return session.response();
    }

    @PostMapping("/refresh")
    AuthResponse refresh(
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        IssuedSession session = authService.refresh(readRefreshToken(request));
        setRefreshCookie(response, session.refreshToken());
        return session.response();
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        authService.logout(readRefreshToken(request));
        clearRefreshCookie(response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    AuthUserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return authService.currentUser(UUID.fromString(jwt.getSubject()));
    }

    private void setRefreshCookie(HttpServletResponse response, String token) {
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(token, securityProperties.refreshToken().ttl()).toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie("", java.time.Duration.ZERO).toString());
    }

    private ResponseCookie refreshCookie(String value, java.time.Duration maxAge) {
        return ResponseCookie.from(securityProperties.refreshToken().cookieName(), value)
            .httpOnly(true)
            .secure(securityProperties.refreshToken().cookieSecure())
            .sameSite("Strict")
            .path("/api/v1/auth")
            .maxAge(maxAge)
            .build();
    }

    private String readRefreshToken(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (securityProperties.refreshToken().cookieName().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
