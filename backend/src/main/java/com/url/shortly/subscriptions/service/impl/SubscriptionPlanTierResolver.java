package com.url.shortly.subscriptions.service.impl;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Component;

import com.url.shortly.subscriptions.repository.SubscriptionRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;
import com.url.shortly.subscriptions.service.PlanTierResolver;

/**
 * FR-15: resolves the account's effective plan from its active subscription.
 *
 * <p>The newest ACTIVE, unexpired row wins; accounts without one are FREE.
 * Called once per authentication when the access token and profile are built,
 * so tier changes take effect at the next sign-in (or refresh).
 */
@Component
public class SubscriptionPlanTierResolver implements PlanTierResolver {

    private final SubscriptionRepository subscriptions;
    private final Clock clock;

    public SubscriptionPlanTierResolver(SubscriptionRepository subscriptions, Clock clock) {
        this.subscriptions = subscriptions;
        this.clock = clock;
    }

    @Override
    public PlanTier tierFor(Long userId) {
        if (userId == null) {
            return PlanTier.FREE;
        }
        return subscriptions
                .findFirstByUserIdAndStatusOrderByStartedAtDesc(userId, SubscriptionStatus.ACTIVE)
                .filter(subscription -> subscription.getEndsAt() == null
                        || subscription.getEndsAt().isAfter(clock.instant()))
                .map(subscription -> subscription.getPlanCode() == null
                        ? PlanTier.FREE : subscription.getPlanCode())
                .orElse(PlanTier.FREE);
    }
}
