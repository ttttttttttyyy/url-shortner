package com.url.shortly.ads.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.url.shortly.shared.config.AppProperties;

/** Per-provider ad timing overrides. */
class AdProviderPolicyResolverTest {

    @Test
    @DisplayName("an override replaces the defaults only for its provider")
    void providerOverride() {
        AppProperties properties = new AppProperties(
                null, null, null,
                null,
                new AppProperties.Ads(true, new AppProperties.Ads.Interstitial(
                        true, "gpt-test", null, null, null,
                        5, 15, Duration.ofSeconds(90),
                        Map.of("gpt-test", new AppProperties.Ads.Interstitial.ProviderPolicy(
                                20, Duration.ofSeconds(30))))),
                null, null, null);
        AdProviderPolicyResolver resolver = new AdProviderPolicyResolver(properties);

        assertThat(resolver.activePolicy()).isEqualTo(new AdProviderPolicy(20, Duration.ofSeconds(30)));
        assertThat(resolver.policyFor("other"))
                .isEqualTo(new AdProviderPolicy(15, Duration.ofSeconds(90)));
    }
}
