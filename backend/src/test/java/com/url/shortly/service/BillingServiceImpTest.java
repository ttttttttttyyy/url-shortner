package com.url.shortly.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.url.shortly.Entities.Subscription;
import com.url.shortly.Repository.SubscriptionRepository;
import com.url.shortly.config.AppProperties;
import com.url.shortly.enums.PlanTier;
import com.url.shortly.enums.SubscriptionStatus;
import com.url.shortly.service.exeptions.PayPalException;
import com.url.shortly.service.imp.BillingServiceImp;

import tools.jackson.databind.ObjectMapper;

/** FR-15 billing: checkout, capture and webhook provisioning rules. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingServiceImpTest {

    private static final Instant NOW = Instant.now();

    @Mock
    private PayPalClient paypal;

    @Mock
    private SubscriptionRepository subscriptions;

    private BillingServiceImp service;

    @BeforeEach
    void setUp() {
        service = new BillingServiceImp(paypal, subscriptions, properties(),
                new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(subscriptions.findAll()).thenReturn(List.of());
    }

    @Test
    @DisplayName("Checkout creates a PayPal order with the configured price")
    void checkout() {
        when(paypal.createOrder("9.99", "USD", "7"))
                .thenReturn(new PayPalClient.Order("order-1", "https://paypal.test/approve"));

        BillingService.Checkout result = service.start(7L);

        assertThat(result.orderId()).isEqualTo("order-1");
        assertThat(result.approvalUrl()).isEqualTo("https://paypal.test/approve");
        assertThat(result.status()).isEqualTo("CREATED");
    }

    @Test
    @DisplayName("A completed capture provisions one PAID subscription")
    void captureProvisionsPaidPlan() {
        when(paypal.captureOrder("order-1")).thenReturn(new PayPalClient.Capture(
                "capture-1", "COMPLETED", "7", "order-1"));

        BillingService.Checkout result = service.capture(7L, "order-1");

        assertThat(result.status()).isEqualTo("COMPLETED");
        ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptions).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(7L);
        assertThat(saved.getValue().getPlanCode()).isEqualTo(PlanTier.PAID);
        assertThat(saved.getValue().getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(saved.getValue().getExternalReference()).isEqualTo("order-1");
        assertThat(saved.getValue().getProvider()).isEqualTo("paypal");
    }

    @Test
    @DisplayName("A capture belonging to another account or not completed is refused")
    void captureRefusesMismatches() {
        when(paypal.captureOrder("order-1")).thenReturn(new PayPalClient.Capture(
                "capture-1", "COMPLETED", "8", "order-1"));
        assertThatThrownBy(() -> service.capture(7L, "order-1"))
                .isInstanceOf(PayPalException.class)
                .hasMessageContaining("does not belong");

        when(paypal.captureOrder("order-2")).thenReturn(new PayPalClient.Capture(
                "capture-2", "DECLINED", "7", "order-2"));
        assertThatThrownBy(() -> service.capture(7L, "order-2"))
                .isInstanceOf(PayPalException.class)
                .hasMessageContaining("not completed");

        verify(subscriptions, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Replaying a webhook for the same order does not create a second plan")
    void webhookIsIdempotent() {
        String body = """
                {"event_type":"PAYMENT.CAPTURE.COMPLETED","resource":{
                  "id":"capture-1",
                  "custom_id":"7",
                  "supplementary_data":{"related_ids":{"order_id":"order-1"}}}}
                """;
        when(paypal.verifyWebhook(anyMap(), anyString())).thenReturn(true);
        java.util.List<Subscription> stored = new java.util.ArrayList<>();
        when(subscriptions.findAll()).thenAnswer(invocation -> List.copyOf(stored));
        when(subscriptions.saveAndFlush(any(Subscription.class))).thenAnswer(invocation -> {
            Subscription saved = invocation.getArgument(0);
            stored.add(saved);
            return saved;
        });

        service.handleWebhook(Map.of(), body);
        service.handleWebhook(Map.of(), body);

        verify(subscriptions, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("An unverified webhook provisions nothing")
    void webhookRequiresVerification() {
        when(paypal.verifyWebhook(anyMap(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> service.handleWebhook(Map.of(), "{}"))
                .isInstanceOf(PayPalException.class)
                .hasMessageContaining("signature");

        verify(subscriptions, never()).saveAndFlush(any());
    }

    private static AppProperties properties() {
        return new AppProperties(
                "https://sho.rt", null, null, null, null, null, null,
                new AppProperties.Billing(
                        new AppProperties.Billing.PayPal("sandbox", "id", "secret", "webhook"),
                        "9.99", "USD"));
    }
}
