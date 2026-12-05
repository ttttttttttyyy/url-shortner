package com.url.shortly.identity.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.identity.support.JwtService.IssuedAccessToken;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.shared.domain.UserRole;

/** FR-05: token claims, timing and signing are cheap to verify without Spring. */
class JwtServiceTest {

    // A real "now" keeps the decoder's timestamp validation happy; the clock is
    // still fixed for the duration of the test, so assertions stay exact.
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final Duration TTL = Duration.ofMinutes(15);
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private final SecretKey key = new SecretKeySpec(
            SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private final NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
            .macAlgorithm(MacAlgorithm.HS256).build();

    private JwtService service;
    private AppProperties.Security.Jwt jwtConfig;

    @BeforeEach
    void setUp() {
        jwtConfig = new AppProperties.Security.Jwt(
                "shortly", "shortly-web", SECRET, TTL,
                Duration.ofDays(7), Duration.ofMinutes(30));
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        service = new JwtService(encoder, properties(jwtConfig), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("issued token carries the documented claims and an exact expiry")
    void issuesSignedTokenWithClaims() {
        AppUser user = user(42L, "Alice@Example.com", UserRole.USER);

        IssuedAccessToken issued = service.issue(user, PlanTier.PAID);
        Jwt token = decoder.decode(issued.token());

        assertThat(token.getSubject()).isEqualTo("42");
        assertThat(token.getClaimAsString("iss")).isEqualTo("shortly");
        assertThat(token.getAudience()).containsExactly("shortly-web");
        assertThat(token.getClaimAsString("email")).isEqualTo("Alice@Example.com");
        assertThat(token.getClaimAsString("role")).isEqualTo("USER");
        assertThat(token.getClaimAsString("tier")).isEqualTo("PAID");
        assertThat(token.getId()).isNotBlank();
        assertThat(token.getIssuedAt()).isEqualTo(NOW);
        assertThat(token.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(issued.expiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(issued.expiresInSeconds()).isEqualTo(TTL.toSeconds());
    }

    @Test
    @DisplayName("a tampered token fails signature validation")
    void rejectsTamperedToken() {
        String token = service.issue(user(1L, "user@example.com", UserRole.USER), PlanTier.FREE).token();
        String[] parts = token.split("\\.");
        String payload = parts[1];
        String changedPayload = (payload.charAt(0) == 'A' ? 'B' : 'A') + payload.substring(1);
        String tampered = parts[0] + "." + changedPayload + "." + parts[2];

        assertThatThrownBy(() -> decoder.decode(tampered))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("a non-positive TTL is a configuration error and issues nothing")
    void rejectsInvalidTtl() {
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        for (Duration bad : List.of(Duration.ZERO, Duration.ofSeconds(-1))) {
            AppProperties.Security.Jwt config = new AppProperties.Security.Jwt(
                    "shortly", "shortly-web", SECRET, bad,
                    Duration.ofDays(7), Duration.ofMinutes(30));
            JwtService broken = new JwtService(
                    encoder, properties(config), Clock.fixed(NOW, ZoneOffset.UTC));

            assertThatThrownBy(() -> broken.issue(
                    user(1L, "user@example.com", UserRole.USER), PlanTier.FREE))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("access-token-ttl");
        }
    }

    private static AppProperties properties(AppProperties.Security.Jwt jwt) {
        return new AppProperties(null, null, null,
                new AppProperties.Security(jwt, null, null, null),
                null, null, null, null);
    }

    private static AppUser user(Long id, String email, UserRole role) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setEmail(email);
        user.setRole(role);
        return user;
    }
}
