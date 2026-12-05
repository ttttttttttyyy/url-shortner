package com.url.shortly.subscriptions.support;

import java.time.Instant;

import com.url.shortly.shared.domain.PlanTier;

/** Effective plan and its capabilities for the authenticated account (FR-15). */
public record AccountPlan(
        PlanTier plan,
        boolean active,
        Instant startedAt,
        Instant endsAt,
        Entitlements entitlements) {

    public record Entitlements(
            int maxLinks,
            boolean customAliases,
            boolean advancedAnalytics,
            boolean passwordProtection,
            boolean adFreeRedirects) {
    }
}
