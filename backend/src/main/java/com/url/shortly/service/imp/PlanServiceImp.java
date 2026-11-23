package com.url.shortly.service.imp;

import java.time.Clock;

import org.springframework.stereotype.Service;

import com.url.shortly.Entities.Subscription;
import com.url.shortly.Repository.SubscriptionRepository;
import com.url.shortly.config.AppProperties;
import com.url.shortly.enums.PlanTier;
import com.url.shortly.enums.SubscriptionStatus;
import com.url.shortly.service.AccountPlan;
import com.url.shortly.service.PlanService;

/** FR-15: reads the active subscription and maps it to configured entitlements. */
@Service
public class PlanServiceImp implements PlanService {

    private final SubscriptionRepository subscriptions;
    private final AppProperties properties;
    private final Clock clock;

    public PlanServiceImp(SubscriptionRepository subscriptions,
                          AppProperties properties,
                          Clock clock) {
        this.subscriptions = subscriptions;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public AccountPlan current(Long userId) {
        Subscription active = subscriptions
                .findFirstByUserIdAndStatusOrderByStartedAtDesc(userId, SubscriptionStatus.ACTIVE)
                .filter(subscription -> subscription.getEndsAt() == null
                        || subscription.getEndsAt().isAfter(clock.instant()))
                .orElse(null);

        PlanTier tier = active == null || active.getPlanCode() == null
                ? PlanTier.FREE
                : active.getPlanCode();
        return new AccountPlan(
                tier,
                active != null,
                active == null ? null : active.getStartedAt(),
                active == null ? null : active.getEndsAt(),
                entitlementsFor(tier));
    }

    private AccountPlan.Entitlements entitlementsFor(PlanTier tier) {
        AppProperties.Plans plans = properties.plans();
        AppProperties.Plans.Plan plan = plans == null ? null
                : tier == PlanTier.PAID ? plans.paid() : plans.free();
        if (plan == null) {
            return new AccountPlan.Entitlements(0, false, false, false, false);
        }
        return new AccountPlan.Entitlements(
                plan.maxLinks(),
                plan.customAliases(),
                plan.advancedAnalytics(),
                plan.passwordProtection(),
                plan.adFreeRedirects());
    }
}
