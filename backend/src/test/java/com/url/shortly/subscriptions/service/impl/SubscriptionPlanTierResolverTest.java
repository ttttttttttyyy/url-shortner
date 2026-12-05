package com.url.shortly.subscriptions.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.url.shortly.subscriptions.entity.Subscription;
import com.url.shortly.subscriptions.repository.SubscriptionRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;
import com.url.shortly.subscriptions.service.impl.SubscriptionPlanTierResolver;

/** FR-15: active subscription resolution and FREE fallback. */
@ExtendWith(MockitoExtension.class)
class SubscriptionPlanTierResolverTest {

    private static final Instant NOW = Instant.now();

    @Mock
    private SubscriptionRepository subscriptions;

    private SubscriptionPlanTierResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new SubscriptionPlanTierResolver(
                subscriptions, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("An active PAID subscription yields PAID; anything else yields FREE")
    void resolveTier() {
        when(subscriptions.findFirstByUserIdAndStatusOrderByStartedAtDesc(
                7L, SubscriptionStatus.ACTIVE)).thenReturn(Optional.of(subscription(PlanTier.PAID, null)));
        assertThat(resolver.tierFor(7L)).isEqualTo(PlanTier.PAID);

        when(subscriptions.findFirstByUserIdAndStatusOrderByStartedAtDesc(
                8L, SubscriptionStatus.ACTIVE)).thenReturn(Optional.empty());
        assertThat(resolver.tierFor(8L)).isEqualTo(PlanTier.FREE);
        assertThat(resolver.tierFor(null)).isEqualTo(PlanTier.FREE);
    }

    @Test
    @DisplayName("An expired ACTIVE subscription is ignored")
    void expiredSubscriptionIsIgnored() {
        when(subscriptions.findFirstByUserIdAndStatusOrderByStartedAtDesc(
                7L, SubscriptionStatus.ACTIVE)).thenReturn(Optional.of(
                        subscription(PlanTier.PAID, NOW.minus(Duration.ofMinutes(1)))));

        assertThat(resolver.tierFor(7L)).isEqualTo(PlanTier.FREE);
    }

    private static Subscription subscription(PlanTier tier, Instant endsAt) {
        Subscription subscription = new Subscription();
        subscription.setPlanCode(tier);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setStartedAt(NOW.minus(Duration.ofDays(1)));
        subscription.setEndsAt(endsAt);
        return subscription;
    }
}
