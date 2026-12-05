package com.url.shortly.subscriptions.service.impl;

import com.url.shortly.subscriptions.service.BillingService;
import com.url.shortly.subscriptions.service.PayPalClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.error.exceptions.PayPalException;
import com.url.shortly.subscriptions.service.impl.BillingServiceImpl;
import com.url.shortly.subscriptions.service.impl.SubscriptionProvisioner;

import tools.jackson.databind.ObjectMapper;

/** FR-15 billing: checkout, capture and webhook provisioning rules. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingServiceImplTest {

    private static final Instant NOW = Instant.now();

    @Mock
    private PayPalClient paypal;

    @Mock
    private SubscriptionProvisioner provisioner;

    private BillingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BillingServiceImpl(paypal, provisioner, properties(),
                new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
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
    @DisplayName("A completed capture provisions the paid plan for that order")
    void captureProvisionsPaidPlan() {
        when(paypal.captureOrder("order-1")).thenReturn(new PayPalClient.Capture(
                "capture-1", "COMPLETED", "7", "order-1"));

        BillingService.Checkout result = service.capture(7L, "order-1");

        assertThat(result.status()).isEqualTo("COMPLETED");
        verify(provisioner).provision(7L, "order-1", NOW);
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

        verify(provisioner, never()).provision(eq(7L), anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("CAPTURE.COMPLETED provisions; ORDER.APPROVED is informational only")
    void onlyCaptureCompletedProvisions() {
        when(paypal.verifyWebhook(anyMap(), anyString())).thenReturn(true);

        service.handleWebhook(Map.of(), """
                {"event_type":"CHECKOUT.ORDER.APPROVED","resource":{
                  "id":"order-1","custom_id":"7"}}
                """);
        verify(provisioner, never()).provision(eq(7L), anyString(), org.mockito.ArgumentMatchers.any());

        service.handleWebhook(Map.of(), """
                {"event_type":"PAYMENT.CAPTURE.COMPLETED","resource":{
                  "id":"capture-1","custom_id":"7",
                  "supplementary_data":{"related_ids":{"order_id":"order-1"}}}}
                """);
        verify(provisioner).provision(7L, "order-1", NOW);
    }

    @Test
    @DisplayName("An unverified webhook provisions nothing")
    void webhookRequiresVerification() {
        when(paypal.verifyWebhook(anyMap(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> service.handleWebhook(Map.of(), "{}"))
                .isInstanceOf(PayPalException.class)
                .hasMessageContaining("signature");

        verify(provisioner, never()).provision(eq(7L), anyString(), org.mockito.ArgumentMatchers.any());
    }

    private static AppProperties properties() {
        return new AppProperties(
                "https://sho.rt", null, null, null, null, null, null,
                new AppProperties.Billing(
                        new AppProperties.Billing.PayPal("sandbox", "id", "secret", "webhook"),
                        "9.99", "USD"));
    }
}
