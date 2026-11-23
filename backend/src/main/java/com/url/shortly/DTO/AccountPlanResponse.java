package com.url.shortly.DTO;

import java.time.Instant;

import com.url.shortly.enums.PlanTier;
import com.url.shortly.service.AccountPlan;

/** Backend view of the caller's active plan and its entitlements. */
public record AccountPlanResponse(
        PlanTier plan,
        boolean active,
        Instant startedAt,
        Instant endsAt,
        EntitlementsResponse entitlements) {

    public record EntitlementsResponse(
            int maxLinks,
            boolean customAliases,
            boolean advancedAnalytics,
            boolean passwordProtection,
            boolean adFreeRedirects) {
    }

    public static AccountPlanResponse from(AccountPlan accountPlan) {
        return new AccountPlanResponse(
                accountPlan.plan(),
                accountPlan.active(),
                accountPlan.startedAt(),
                accountPlan.endsAt(),
                new EntitlementsResponse(
                        accountPlan.entitlements().maxLinks(),
                        accountPlan.entitlements().customAliases(),
                        accountPlan.entitlements().advancedAnalytics(),
                        accountPlan.entitlements().passwordProtection(),
                        accountPlan.entitlements().adFreeRedirects()));
    }
}
