package com.example.ordering.auth.service;

import com.example.ordering.auth.domain.RefreshToken;
import com.example.ordering.auth.dto.AuthResponse;
import com.example.ordering.auth.dto.AuthUserResponse;
import com.example.ordering.auth.dto.LoginRequest;
import com.example.ordering.auth.dto.RegisterRequest;
import com.example.ordering.auth.repository.RefreshTokenRepository;
import com.example.ordering.auth.security.SecurityProperties;
import com.example.ordering.common.exception.DomainAuthenticationException;
import com.example.ordering.common.exception.DuplicateResourceException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.user.domain.Role;
import com.example.ordering.user.domain.RoleName;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.domain.UserStatus;
import com.example.ordering.user.repository.RoleRepository;
import com.example.ordering.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String DUMMY_PASSWORD_HASH =
        "$2a$12$aE6iaEN22Lp8vtTMBcExaurTgsQBjeygkYjuSJ2HJtCYTojQdxdnu";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SecurityProperties securityProperties;

    public AuthService(
        UserRepository userRepository,
        RoleRepository roleRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        SecurityProperties securityProperties
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.securityProperties = securityProperties;
    }

    @Transactional
    public IssuedSession register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("EMAIL_ALREADY_REGISTERED", "An account already exists for this email");
        }

        Role customerRole = roleRepository.findByName(RoleName.ROLE_CUSTOMER)
            .orElseThrow(() -> new IllegalStateException("ROLE_CUSTOMER is not configured"));
        User user = userRepository.save(new User(
            email,
            passwordEncoder.encode(request.password()),
            request.name().trim(),
            customerRole
        ));
        return issueSession(user);
    }

    @Transactional
    public IssuedSession login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(
            request.password(),
            user == null ? DUMMY_PASSWORD_HASH : user.getPasswordHash()
        );
        if (user == null || !passwordMatches) {
            log.atWarn()
                .addKeyValue("event", "authentication_failed")
                .addKeyValue("email", email)
                .log("Authentication failed");
            throw new DomainAuthenticationException("INVALID_CREDENTIALS", "Email or password is incorrect");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            log.atWarn()
                .addKeyValue("event", "authentication_disabled")
                .addKeyValue("userId", user.getPublicId())
                .log("Authentication rejected for disabled account");
            throw new DomainAuthenticationException("ACCOUNT_DISABLED", "This account is disabled");
        }
        return issueSession(user);
    }

    @Transactional
    public IssuedSession refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefreshToken();
        }

        RefreshToken current = refreshTokenRepository.findForRotation(hash(rawRefreshToken))
            .orElseThrow(this::invalidRefreshToken);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (!current.isActiveAt(now) || current.getUser().getStatus() != UserStatus.ACTIVE) {
            throw invalidRefreshToken();
        }

        String nextRawToken = generateRefreshToken();
        RefreshToken replacement = refreshTokenRepository.save(new RefreshToken(
            current.getUser(),
            hash(nextRawToken),
            now.plus(securityProperties.refreshToken().ttl())
        ));
        current.rotateTo(replacement.getPublicId(), now);
        return session(current.getUser(), nextRawToken);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(hash(rawRefreshToken))
            .ifPresent(token -> token.revoke(OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @Transactional(readOnly = true)
    public AuthUserResponse currentUser(UUID publicId) {
        return userRepository.findByPublicId(publicId)
            .map(AuthUserResponse::from)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User was not found"));
    }

    private IssuedSession issueSession(User user) {
        String rawRefreshToken = generateRefreshToken();
        refreshTokenRepository.save(new RefreshToken(
            user,
            hash(rawRefreshToken),
            OffsetDateTime.now(ZoneOffset.UTC).plus(securityProperties.refreshToken().ttl())
        ));
        return session(user, rawRefreshToken);
    }

    private IssuedSession session(User user, String rawRefreshToken) {
        return new IssuedSession(
            new AuthResponse(
                jwtService.createAccessToken(user),
                "Bearer",
                jwtService.accessTokenLifetimeSeconds(),
                AuthUserResponse.from(user)
            ),
            rawRefreshToken
        );
    }

    private String generateRefreshToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private DomainAuthenticationException invalidRefreshToken() {
        return new DomainAuthenticationException("INVALID_REFRESH_TOKEN", "Refresh token is invalid or expired");
    }
}
