package com.url.shortly.subscriptions.service.impl;

import java.time.Instant;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.subscriptions.entity.Subscription;
import com.url.shortly.subscriptions.repository.SubscriptionRepository;
import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;
import com.url.shortly.audit.service.AuditService;

/**
 * Isolated, idempotent subscription provisioning (FR-15).
 *
 * <p>Runs in its own transaction so a lost insert race for the same PayPal
 * order can be swallowed as a duplicate without poisoning the caller's
 * transaction. The unique constraint on {@code external_reference} is the
 * final authority; the pre-check is only a fast path.
 */
@Component
public class SubscriptionProvisioner {

    private final SubscriptionRepository subscriptions;
    private final AuditService audit;

    public SubscriptionProvisioner(SubscriptionRepository subscriptions, AuditService audit) {
        this.subscriptions = subscriptions;
        this.audit = audit;
    }

    /** @return true when a new paid subscription was created. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean provision(Long userId, String orderId, Instant now) {
        if (subscriptions.findByExternalReference(orderId).isPresent()) {
            return false;
        }

        subscriptions.findByUserIdAndStatusAndPlanCode(
                        userId, SubscriptionStatus.ACTIVE, PlanTier.PAID)
                .forEach(previous -> {
                    previous.setStatus(SubscriptionStatus.CANCELED);
                    previous.setEndsAt(now);
                    subscriptions.save(previous);
                    audit.record(AuditAction.SUBSCRIPTION_CANCELED, null, "SUBSCRIPTION",
                            previous.getId(), "Replaced by PayPal order " + orderId);
                });
        subscriptions.flush();

        Subscription paid = new Subscription();
        paid.setUserId(userId);
        paid.setPlanCode(PlanTier.PAID);
        paid.setStatus(SubscriptionStatus.ACTIVE);
        paid.setStartedAt(now);
        paid.setProvider("paypal");
        paid.setExternalReference(orderId);

        try {
            subscriptions.saveAndFlush(paid);
            audit.record(AuditAction.SUBSCRIPTION_ACTIVATED, null, "SUBSCRIPTION",
                    paid.getId(), "PayPal order " + orderId);
            return true;
        } catch (DataIntegrityViolationException duplicate) {
            // Another capture/webhook for this order committed first.
            return false;
        }
    }
}
