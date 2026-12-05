package com.url.shortly.subscriptions.repository;

import java.util.List;
import java.util.Optional;

import com.url.shortly.shared.domain.PlanTier;

import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.subscriptions.entity.Subscription;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    /** Newest active assignment is the account's current plan. */
    Optional<Subscription> findFirstByUserIdAndStatusOrderByStartedAtDesc(
            Long userId, SubscriptionStatus status);

    List<Subscription> findByUserIdOrderByStartedAtDesc(Long userId);

    Optional<Subscription> findByExternalReference(String externalReference);

    List<Subscription> findByUserIdAndStatusAndPlanCode(
            Long userId, com.url.shortly.subscriptions.enums.SubscriptionStatus status, PlanTier planCode);
}
