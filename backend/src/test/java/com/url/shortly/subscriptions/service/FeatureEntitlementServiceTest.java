package com.url.shortly.subscriptions.service;

import com.url.shortly.subscriptions.service.FeatureEntitlementService;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.service.FeatureEntitlementService.Feature;

/** FR-15: plan flags are the single source of feature entitlement. */
class FeatureEntitlementServiceTest {

    private final FeatureEntitlementService service = new FeatureEntitlementService(properties());

    @Test
    @DisplayName("Free and paid flags are applied by tier; guests get nothing")
    void flagsByTier() {
        assertThat(service.allows(PlanTier.FREE, Feature.CUSTOM_ALIASES)).isFalse();
        assertThat(service.allows(PlanTier.FREE, Feature.PASSWORD_PROTECTION)).isFalse();
        assertThat(service.allows(PlanTier.FREE, Feature.ADVANCED_ANALYTICS)).isFalse();
        assertThat(service.allows(PlanTier.FREE, Feature.AD_FREE_REDIRECTS)).isFalse();

        assertThat(service.allows(PlanTier.PAID, Feature.CUSTOM_ALIASES)).isTrue();
        assertThat(service.allows(PlanTier.PAID, Feature.PASSWORD_PROTECTION)).isTrue();
        assertThat(service.allows(PlanTier.PAID, Feature.ADVANCED_ANALYTICS)).isTrue();
        assertThat(service.allows(PlanTier.PAID, Feature.AD_FREE_REDIRECTS)).isTrue();

        assertThat(service.allows(PlanTier.GUEST, Feature.CUSTOM_ALIASES)).isFalse();
        assertThat(service.allows(null, Feature.CUSTOM_ALIASES)).isFalse();
    }

    private static AppProperties properties() {
        return new AppProperties(
                "https://sho.rt", null, null, null, null,
                new AppProperties.Plans(
                        new AppProperties.Plans.Plan(100, false, false, false, false),
                        new AppProperties.Plans.Plan(-1, true, true, true, true)),
                new AppProperties.Analytics(Duration.ofHours(24), 365, "country", true), null);
    }
}
