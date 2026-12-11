package com.url.shortly.ads.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.url.shortly.ads.support.AdProviderPolicyResolver;
import com.url.shortly.ads.support.AdTarget;
import com.url.shortly.shared.config.AppProperties;

/** FR-14: ad eligibility and continue-token binding. */
class AdInterstitialServiceImplTest {

    private static final Instant NOW = Instant.now();

    private AdInterstitialServiceImpl service;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                "https://sho.rt", null, null,
                new AppProperties.Security(
                        new AppProperties.Security.Jwt(
                                "shortly", "shortly-web", "secret",
                                Duration.ofMinutes(15), Duration.ofDays(7),
                                Duration.ofMinutes(30)),
                        null, null, null),
                new AppProperties.Ads(true, new AppProperties.Ads.Interstitial(
                        true, "none", null, null, null, 5, 15, Duration.ofSeconds(90), Map.of())),
                null, null, null);
        service = new AdInterstitialServiceImpl(properties,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new SecretKeySpec("test-only-secret-at-least-32-bytes-long".getBytes(
                        StandardCharsets.UTF_8), "HmacSHA256"),
                new AdProviderPolicyResolver(properties));
    }

    @Test
    @DisplayName("guest and free links need an ad; paid links do not")
    void eligibilityFollowsTierAtCreation() {
        assertThat(service.requiresInterstitial(target(true))).isTrue();
        assertThat(service.requiresInterstitial(target(false))).isFalse();
    }

    @Test
    @DisplayName("a continue token is bound to one link and rejects tampering")
    void continueTokenIsLinkScoped() {
        AdTarget link = target(true);
        AdTarget other = new AdTarget(99L, "other1", true);

        String token = service.issueContinueToken(link);

        assertThat(token).isNotBlank();
        assertThat(service.continueTokenValid(token, link)).isTrue();
        assertThat(service.continueTokenValid(token, other)).isFalse();
        assertThat(service.continueTokenValid("tampered.token", link)).isFalse();
        assertThat(service.continueTokenValid(null, link)).isFalse();
    }

    private static AdTarget target(boolean showAd) {
        return new AdTarget(7L, "adlink1", showAd);
    }
}
