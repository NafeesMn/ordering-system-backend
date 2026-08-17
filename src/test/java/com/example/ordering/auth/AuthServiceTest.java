package com.example.ordering.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

import com.example.ordering.auth.domain.RefreshToken;
import com.example.ordering.auth.dto.LoginRequest;
import com.example.ordering.auth.dto.RegisterRequest;
import com.example.ordering.auth.repository.RefreshTokenRepository;
import com.example.ordering.auth.security.SecurityProperties;
import com.example.ordering.auth.service.AuthService;
import com.example.ordering.auth.service.JwtService;
import com.example.ordering.auth.service.IssuedSession;
import com.example.ordering.common.exception.DomainAuthenticationException;
import com.example.ordering.user.domain.Role;
import com.example.ordering.user.domain.RoleName;
import com.example.ordering.user.domain.User;
import com.example.ordering.user.repository.RoleRepository;
import com.example.ordering.user.repository.UserRepository;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock RoleRepository roleRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @Mock Role customerRole;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        SecurityProperties properties = new SecurityProperties(
            new SecurityProperties.Jwt("ordering-system", Duration.ofMinutes(15), "test-secret", false),
            new SecurityProperties.RefreshToken(Duration.ofDays(7), "refresh", false)
        );
        authService = new AuthService(
            userRepository, roleRepository, refreshTokenRepository, passwordEncoder, jwtService, properties
        );
        lenient().when(jwtService.createAccessToken(any(User.class))).thenReturn("signed-access-token");
        lenient().when(jwtService.accessTokenLifetimeSeconds()).thenReturn(900L);
        lenient().when(customerRole.getName()).thenReturn(RoleName.ROLE_CUSTOMER);
    }

    @Test
    void registrationNormalizesIdentityHashesSecretsAndForcesCustomerRole() {
        when(roleRepository.findByName(RoleName.ROLE_CUSTOMER)).thenReturn(Optional.of(customerRole));
        when(passwordEncoder.encode("correct-horse-battery")).thenReturn("bcrypt-hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        IssuedSession session = authService.register(new RegisterRequest(
            "  Amina@Example.COM ", "correct-horse-battery", "  Amina  "
        ));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();
        assertThat(saved.getEmail()).isEqualTo("amina@example.com");
        assertThat(saved.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.getName()).isEqualTo("Amina");
        assertThat(saved.getRoles()).extracting(Role::getName).containsExactly(RoleName.ROLE_CUSTOMER);
        assertThat(session.refreshToken()).hasSize(43).doesNotContain("bcrypt-hash");

        ArgumentCaptor<RefreshToken> refreshCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(refreshCaptor.capture());
        assertThat(ReflectionTestUtils.getField(refreshCaptor.getValue(), "tokenHash").toString()).hasSize(64);
    }

    @Test
    void unknownLoginPerformsDummyHashComparisonAndReturnsStableFailure() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("Missing@Example.com", "not-the-password")))
            .isInstanceOf(DomainAuthenticationException.class)
            .hasMessage("Email or password is incorrect");

        ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder).matches(org.mockito.ArgumentMatchers.eq("not-the-password"), hashCaptor.capture());
        assertThat(hashCaptor.getValue()).startsWith("$2a$12$");
    }

    @Test
    void refreshRotatesThePersistedTokenAndNeverReusesTheRawSecret() {
        User user = new User("amina@example.com", "hash", "Amina", customerRole);
        RefreshToken current = new RefreshToken(user, "old-hash", OffsetDateTime.now().plusDays(1));
        when(refreshTokenRepository.findForRotation(anyString())).thenReturn(Optional.of(current));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        IssuedSession session = authService.refresh("old-raw-secret");

        assertThat(session.refreshToken()).hasSize(43).isNotEqualTo("old-raw-secret");
        assertThat(current.isActiveAt(OffsetDateTime.now())).isFalse();
        ArgumentCaptor<String> lookup = ArgumentCaptor.forClass(String.class);
        verify(refreshTokenRepository).findForRotation(lookup.capture());
        assertThat(lookup.getValue()).hasSize(64).doesNotContain("old-raw-secret");
    }
}
