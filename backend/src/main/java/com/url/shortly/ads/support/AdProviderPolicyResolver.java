package com.url.shortly.ads.support;

import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.url.shortly.shared.config.AppProperties;

/**
 * Resolves the active interstitial policy from the global defaults plus an
 * optional override for the configured provider. Different ad networks can
 * require different minimum view times and suppression windows.
 */
@Component
public class AdProviderPolicyResolver {

    private final AppProperties properties;

    public AdProviderPolicyResolver(AppProperties properties) {
        this.properties = properties;
    }

    /** Policy for the provider currently selected by {@code ADS_PROVIDER}. */
    public AdProviderPolicy activePolicy() {
        return policyFor(properties.ads().interstitial().provider());
    }

    public AdProviderPolicy policyFor(String provider) {
        AppProperties.Ads.Interstitial config = properties.ads().interstitial();
        int waitSeconds = config.waitSeconds();
        Duration ttl = config.continueTokenTtl();

        AppProperties.Ads.Interstitial.ProviderPolicy override = findOverride(config.providers(), provider);
        if (override != null) {
            if (override.waitSeconds() != null) {
                waitSeconds = override.waitSeconds();
            }
            if (override.continueTokenTtl() != null) {
                ttl = override.continueTokenTtl();
            }
        }

        return new AdProviderPolicy(
                waitSeconds <= 0 ? 15 : waitSeconds,
                ttl == null || ttl.isZero() || ttl.isNegative() ? Duration.ofSeconds(90) : ttl);
    }

    private static AppProperties.Ads.Interstitial.ProviderPolicy findOverride(
            Map<String, AppProperties.Ads.Interstitial.ProviderPolicy> providers, String provider) {
        if (providers == null || provider == null) {
            return null;
        }
        AppProperties.Ads.Interstitial.ProviderPolicy exact = providers.get(provider);
        if (exact != null) {
            return exact;
        }
        return providers.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(provider))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }
}
