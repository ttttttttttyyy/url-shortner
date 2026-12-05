package com.url.shortly.subscriptions.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import com.url.shortly.subscriptions.entity.Subscription;
import com.url.shortly.subscriptions.repository.SubscriptionRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;
import com.url.shortly.subscriptions.service.impl.SubscriptionProvisioner;
import com.url.shortly.audit.service.AuditService;

/** FR-15: DB-backed idempotency for PayPal subscription provisioning. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SubscriptionProvisionerTest {

    private static final Instant NOW = Instant.now();

    @Mock
    private SubscriptionRepository subscriptions;

    @Mock
    private AuditService audit;

    private SubscriptionProvisioner provisioner;

    @BeforeEach
    void setUp() {
        provisioner = new SubscriptionProvisioner(subscriptions, audit);
        when(subscriptions.findByExternalReference("order-1")).thenReturn(Optional.empty());
        when(subscriptions.findByUserIdAndStatusAndPlanCode(
                7L, SubscriptionStatus.ACTIVE, PlanTier.PAID)).thenReturn(List.of());
    }

    @Test
    @DisplayName("First provisioning creates one PAID subscription and cancels the previous one")
    void firstProvisioningWins() {
        Subscription previous = new Subscription();
        previous.setStatus(SubscriptionStatus.ACTIVE);
        previous.setPlanCode(PlanTier.PAID);
        when(subscriptions.findByUserIdAndStatusAndPlanCode(
                7L, SubscriptionStatus.ACTIVE, PlanTier.PAID)).thenReturn(List.of(previous));

        assertThat(provisioner.provision(7L, "order-1", NOW)).isTrue();

        assertThat(previous.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(previous.getEndsAt()).isEqualTo(NOW);
        ArgumentCaptor<Subscription> created = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptions).saveAndFlush(created.capture());
        assertThat(created.getValue().getExternalReference()).isEqualTo("order-1");
        assertThat(created.getValue().getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    @DisplayName("An order that already has a subscription is a no-op")
    void existingOrderIsNoOp() {
        when(subscriptions.findByExternalReference("order-1"))
                .thenReturn(Optional.of(new Subscription()));

        assertThat(provisioner.provision(7L, "order-1", NOW)).isFalse();
        verify(subscriptions, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A lost insert race is swallowed as idempotent success")
    void duplicateInsertIsSwallowed() {
        when(subscriptions.saveAndFlush(any(Subscription.class)))
                .thenThrow(new DataIntegrityViolationException("ux_subscription_external_reference"));

        assertThat(provisioner.provision(7L, "order-1", NOW)).isFalse();
    }
}
