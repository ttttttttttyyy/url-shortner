package com.url.shortly.subscriptions;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.links.LinkStatus;
import com.url.shortly.links.LinkRepository;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.PlanQuotaService;
import com.url.shortly.shared.error.PlanQuotaExceededException;

/** FR-19: link-count quotas read from `app.plans.*.max-links`. */
@Service
public class PlanQuotaServiceImpl implements PlanQuotaService {

    private final LinkRepository links;
    private final AppProperties properties;

    public PlanQuotaServiceImpl(LinkRepository links, AppProperties properties) {
        AppProperties.Plans plans = properties.plans();
        if (plans == null || plans.free() == null || plans.paid() == null) {
            // A missing plan config would silently block all authenticated
            // creation with a zero quota; fail fast like UrlValidator does for
            // a missing app.base-url.
            throw new IllegalStateException(
                    "app.plans.free and app.plans.paid must be configured");
        }
        this.links = links;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public void checkLinkCreation(Long ownerId, PlanTier tier) {
        QuotaStatus status = linkQuota(ownerId, tier);
        if (!status.unlimited() && status.used() >= status.limit()) {
            throw new PlanQuotaExceededException(status.limit());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public QuotaStatus linkQuota(Long ownerId, PlanTier tier) {
        // Guests have no account quota; their abuse control is rate limiting.
        if (ownerId == null || tier == null || tier == PlanTier.GUEST) {
            return new QuotaStatus(0, 0, true);
        }

        int limit = maxLinks(tier);
        long used = links.countByOwnerIdAndStatusNot(ownerId, LinkStatus.DELETED);
        return new QuotaStatus(used, limit, limit < 0);
    }

    private int maxLinks(PlanTier tier) {
        AppProperties.Plans plans = properties.plans();
        return tier == PlanTier.PAID ? plans.paid().maxLinks() : plans.free().maxLinks();
    }
}
