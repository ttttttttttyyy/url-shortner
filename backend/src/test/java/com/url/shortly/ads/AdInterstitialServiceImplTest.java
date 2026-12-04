package com.url.shortly.ads;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.url.shortly.links.Link;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.ads.AdInterstitialServiceImpl;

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
                        true, "none", null, 0, true, Duration.ofMinutes(10))),
                null, null, null);
        service = new AdInterstitialServiceImpl(properties,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new SecretKeySpec("test-only-secret-at-least-32-bytes-long".getBytes(
                        StandardCharsets.UTF_8), "HmacSHA256"));
    }

    @Test
    @DisplayName("guest and free links need an ad; paid links do not")
    void eligibilityFollowsTierAtCreation() {
        assertThat(service.requiresInterstitial(link(true))).isTrue();
        assertThat(service.requiresInterstitial(link(false))).isFalse();
    }

    @Test
    @DisplayName("a continue token is bound to one link and rejects tampering")
    void continueTokenIsLinkScoped() {
        Link link = link(true);
        Link other = link(true);
        other.setId(99L);
        other.setShortCode("other1");

        String token = service.issueContinueToken(link);

        assertThat(token).isNotBlank();
        assertThat(service.continueTokenValid(token, link)).isTrue();
        assertThat(service.continueTokenValid(token, other)).isFalse();
        assertThat(service.continueTokenValid("tampered.token", link)).isFalse();
        assertThat(service.continueTokenValid(null, link)).isFalse();
    }

    private static Link link(boolean showAd) {
        Link link = new Link();
        link.setId(7L);
        link.setShortCode("adlink1");
        link.setShowAd(showAd);
        return link;
    }
}
