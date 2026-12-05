package com.url.shortly.subscriptions.service;

import com.url.shortly.shared.domain.PlanTier;

/** FR-19: configurable, per-plan link quotas. */
public interface PlanQuotaService {

    /** Rejects creation when the owner's plan quota is exhausted. */
    void checkLinkCreation(Long ownerId, PlanTier tier);

    /** Current usage for the authenticated account. */
    QuotaStatus linkQuota(Long ownerId, PlanTier tier);

    record QuotaStatus(long used, int limit, boolean unlimited) {
    }
}
