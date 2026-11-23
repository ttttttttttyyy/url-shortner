package com.url.shortly.Repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.Entities.Subscription;
import com.url.shortly.enums.SubscriptionStatus;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    /** Newest active assignment is the account's current plan. */
    Optional<Subscription> findFirstByUserIdAndStatusOrderByStartedAtDesc(
            Long userId, SubscriptionStatus status);

    List<Subscription> findByUserIdOrderByStartedAtDesc(Long userId);
}
