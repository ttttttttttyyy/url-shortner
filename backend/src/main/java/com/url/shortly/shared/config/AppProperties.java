package com.url.shortly.shared.config;


import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Type-safe binding for the {@code app.*} settings declared in application.yml.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("http://localhost:10004") String baseUrl,
        ShortCode shortCode,
        Link link,
        Security security,
        Ads ads,
        Plans plans,
        Analytics analytics,
        Billing billing) {

    /**
     * PayPal billing configuration. Credentials come from the environment only;
     * there are deliberately no production values in source control.
     */
    public record Billing(
            PayPal paypal,
            @DefaultValue("9.99") String paidPriceAmount,
            @DefaultValue("USD") String paidPriceCurrency) {

        public record PayPal(
                @DefaultValue("sandbox") String mode,
                String clientId,
                String clientSecret,
                String webhookId) {

            public boolean live() {
                return "live".equalsIgnoreCase(mode);
            }
        }
    }

    public record ShortCode(
            @DefaultValue("6") int guestMinLength,
            @DefaultValue("5") int freeMinLength,
            @DefaultValue("4") int paidMinLength,
            @DefaultValue("32") int maxLength,
            @DefaultValue("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz") String alphabet,
            @DefaultValue("10") int maxGenerationAttempts,
            List<String> reservedAliases) {

        public ShortCode {
            if (reservedAliases == null) {
                reservedAliases = List.of();
            }
        }
    }

    public record Link(
            @DefaultValue("0") int defaultExpirationDays,
            @DefaultValue("3650") int maxExpirationDays,
            @DefaultValue("30") int guestRetentionDays,
            Password password) {

        public record Password(
                @DefaultValue("8") int minLength,
                @DefaultValue("128") int maxLength) {
        }
    }

    public record Security(
            Jwt jwt,
            Cors cors,
            RateLimit rateLimit,
            Auth auth) {

        public record Jwt(
                @DefaultValue("shortly") String issuer,
                @DefaultValue("shortly-web") String audience,
                String secret,
                @DefaultValue("15m") Duration accessTokenTtl,
                @DefaultValue("7d") Duration refreshTokenTtl,
                @DefaultValue("30m") Duration linkAccessTokenTtl) {
        }

        public record Cors(
                List<String> allowedOrigins,
                List<String> allowedMethods,
                List<String> allowedHeaders,
                List<String> exposedHeaders,
                @DefaultValue("true") boolean allowCredentials,
                @DefaultValue("3600") long maxAge) {
        }

        /**
         * Refresh-session and password-hashing settings. The refresh cookie is
         * host-only and path-scoped to the authentication routes; it must be
         * {@code Secure} everywhere except plain-HTTP local development.
         */
        public record Auth(
                @DefaultValue("SHORTLY_REFRESH") String refreshCookieName,
                @DefaultValue("/api/v1/auth") String refreshCookiePath,
                @DefaultValue("true") boolean refreshCookieSecure,
                @DefaultValue("Lax") String refreshCookieSameSite,
                @DefaultValue("10") int bcryptStrength) {
        }

        public record RateLimit(
                @DefaultValue("true") boolean enabled,
                @DefaultValue("1m") Duration window,
                @DefaultValue("5") int guestLinkCreation,
                @DefaultValue("50") int guestLinkCreationDaily,
                @DefaultValue("0") int globalGuestLinkCreation,
                @DefaultValue("30") int userLinkCreation,
                @DefaultValue("120") int paidLinkCreation,
                @DefaultValue("10") int loginAttempts,
                @DefaultValue("10") int passwordVerification,
                @DefaultValue("60") int loginIpAttempts,
                @DefaultValue("5") int registrationAttempts,
                @DefaultValue("10") int reportAttempts) {
        }
    }

    public record Ads(
            @DefaultValue("true") boolean enabled,
            Interstitial interstitial) {

        public record Interstitial(
                @DefaultValue("true") boolean enabled,
                @DefaultValue("none") String provider,
                String scriptUrl,
                @DefaultValue("/6355419/Travel/Europe/France/Paris") String adSlot,
                @DefaultValue("https://securepubads.g.doubleclick.net/tag/js/gpt.js") String gptScriptUrl,
                @DefaultValue("5") int adCount,
                @DefaultValue("15") int waitSeconds,
                @DefaultValue("90s") Duration continueTokenTtl,
                Map<String, ProviderPolicy> providers) {

            /** Optional per-provider override; null fields inherit the defaults. */
            public record ProviderPolicy(Integer waitSeconds, Duration continueTokenTtl) {
            }
        }
    }

    public record Plans(
            Plan free,
            Plan paid) {

        /**
         * Descriptive capabilities of a plan. FR-08/FR-13 enforce entitlement
         * from the signed tier claim; FR-15 will connect these flags to the
         * resolved subscription instead of creating a second gate.
         */
        public record Plan(
                int maxLinks,
                boolean customAliases,
                boolean advancedAnalytics,
                boolean passwordProtection,
                boolean adFreeRedirects) {
        }
    }

    public record Analytics(
            @DefaultValue("24h") Duration uniqueClickWindow,
            @DefaultValue("365") int retentionDays,
            @DefaultValue("country") String geoGranularity,
            @DefaultValue("true") boolean anonymizeIp,
            @DefaultValue("./data/geo") String geoDbDir,
            @DefaultValue("true") boolean geoAutoUpdate) {
    }
}
