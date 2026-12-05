package com.url.shortly.subscriptions.service;

import org.springframework.stereotype.Service;

import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;

/**
 * FR-15: single source of truth for feature entitlements.
 *
 * <p>The active plan tier selects which `app.plans.*` flag set applies. Guests
 * have no entitlements. FR-19 will add quota enforcement on top.
 */
@Service
public class FeatureEntitlementService {

    public enum Feature {
        CUSTOM_ALIASES,
        ADVANCED_ANALYTICS,
        PASSWORD_PROTECTION,
        AD_FREE_REDIRECTS
    }

    private final AppProperties properties;

    public FeatureEntitlementService(AppProperties properties) {
        this.properties = properties;
    }

    public boolean allows(PlanTier tier, Feature feature) {
        if (tier == null) {
            return false;
        }
        AppProperties.Plans plans = properties.plans();
        if (plans == null) {
            return false;
        }
        AppProperties.Plans.Plan plan = switch (tier) {
            case PAID -> plans.paid();
            case FREE -> plans.free();
            case GUEST -> null;
        };
        if (plan == null) {
            return false;
        }
        return switch (feature) {
            case CUSTOM_ALIASES -> plan.customAliases();
            case ADVANCED_ANALYTICS -> plan.advancedAnalytics();
            case PASSWORD_PROTECTION -> plan.passwordProtection();
            case AD_FREE_REDIRECTS -> plan.adFreeRedirects();
        };
    }
}
