package com.url.shortly.service.imp;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.Entities.Subscription;
import com.url.shortly.Repository.SubscriptionRepository;
import com.url.shortly.config.AppProperties;
import com.url.shortly.enums.PlanTier;
import com.url.shortly.enums.SubscriptionStatus;
import com.url.shortly.service.BillingService;
import com.url.shortly.service.PayPalClient;
import com.url.shortly.service.exeptions.PayPalException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * FR-15: checkout, capture and webhook provisioning.
 *
 * <p>PayPal is the only provider and accepts both PayPal balance and card.
 * The buyer's user id travels as the order's {@code custom_id}; a capture is
 * provisioned only when that id matches the authenticated caller (or, for a
 * webhook, after PayPal's signature has been verified).
 */
@Service
public class BillingServiceImp implements BillingService {

    private static final String CAPTURE_COMPLETED = "PAYMENT.CAPTURE.COMPLETED";
    private static final String ORDER_APPROVED = "CHECKOUT.ORDER.APPROVED";

    private final PayPalClient paypal;
    private final SubscriptionRepository subscriptions;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BillingServiceImp(PayPalClient paypal,
                             SubscriptionRepository subscriptions,
                             AppProperties properties,
                             ObjectMapper objectMapper,
                             Clock clock) {
        this.paypal = paypal;
        this.subscriptions = subscriptions;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    public Checkout start(Long userId) {
        AppProperties.Billing billing = requireBilling();
        PayPalClient.Order order = paypal.createOrder(
                billing.paidPriceAmount(), billing.paidPriceCurrency(), userId.toString());
        return new Checkout(order.id(), order.approvalUrl(), "CREATED");
    }

    @Override
    @Transactional
    public Checkout capture(Long userId, String orderId) {
        PayPalClient.Capture capture = paypal.captureOrder(orderId);
        if (!"COMPLETED".equalsIgnoreCase(capture.status())) {
            throw new PayPalException("PayPal payment was not completed");
        }
        if (!userId.toString().equals(capture.customId())) {
            throw new PayPalException("PayPal order does not belong to this account");
        }
        provision(userId, capture.orderId());
        return new Checkout(capture.orderId(), null, capture.status());
    }

    @Override
    @Transactional
    public void handleWebhook(Map<String, String> headers, String rawBody) {
        if (!paypal.verifyWebhook(headers, rawBody)) {
            throw new PayPalException("PayPal webhook signature could not be verified");
        }

        JsonNode event;
        try {
            event = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new PayPalException("Webhook body was unreadable", ex);
        }

        String type = text(event, "event_type");
        if (!CAPTURE_COMPLETED.equals(type) && !ORDER_APPROVED.equals(type)) {
            return;
        }

        JsonNode resource = event.path("resource");
        String customId = text(resource, "custom_id");
        if (customId == null) {
            customId = text(resource.path("purchase_units").path(0), "custom_id");
        }
        String orderId = text(resource.path("supplementary_data").path("related_ids"), "order_id");
        if (orderId == null) {
            orderId = text(resource, "id");
        }
        if (customId == null || orderId == null || !customId.matches("\\d+")) {
            throw new PayPalException("Webhook did not identify a buyer and order");
        }

        provision(Long.valueOf(customId), orderId);
    }

    /** Idempotent: one active paid subscription per completed PayPal order. */
    private void provision(Long userId, String orderId) {
        if (subscriptions.findAll().stream()
                .anyMatch(subscription -> orderId.equals(subscription.getExternalReference()))) {
            return;
        }

        Instant now = clock.instant();
        subscriptions.findAll().stream()
                .filter(subscription -> subscription.getUserId().equals(userId)
                        && subscription.getStatus() == SubscriptionStatus.ACTIVE
                        && subscription.getPlanCode() == PlanTier.PAID)
                .forEach(subscription -> {
                    subscription.setStatus(SubscriptionStatus.CANCELED);
                    subscription.setEndsAt(now);
                    subscriptions.save(subscription);
                });

        Subscription paid = new Subscription();
        paid.setUserId(userId);
        paid.setPlanCode(PlanTier.PAID);
        paid.setStatus(SubscriptionStatus.ACTIVE);
        paid.setStartedAt(now);
        paid.setProvider("paypal");
        paid.setExternalReference(orderId);
        subscriptions.saveAndFlush(paid);
    }

    private AppProperties.Billing requireBilling() {
        AppProperties.Billing billing = properties.billing();
        if (billing == null || billing.paypal() == null) {
            throw new PayPalException("Billing is not configured");
        }
        return billing;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            return null;
        }
        return value.asText();
    }
}
