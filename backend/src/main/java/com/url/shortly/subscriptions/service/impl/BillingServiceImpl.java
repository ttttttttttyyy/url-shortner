package com.url.shortly.subscriptions.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.subscriptions.service.BillingService;
import com.url.shortly.subscriptions.service.PayPalClient;
import com.url.shortly.shared.error.exceptions.PayPalException;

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
public class BillingServiceImpl implements BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingServiceImpl.class);
    private static final String CAPTURE_COMPLETED = "PAYMENT.CAPTURE.COMPLETED";
    private static final String ORDER_APPROVED = "CHECKOUT.ORDER.APPROVED";

    private final PayPalClient paypal;
    private final SubscriptionProvisioner provisioner;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BillingServiceImpl(PayPalClient paypal,
                             SubscriptionProvisioner provisioner,
                             AppProperties properties,
                             ObjectMapper objectMapper,
                             Clock clock) {
        this.paypal = paypal;
        this.provisioner = provisioner;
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
        if (ORDER_APPROVED.equals(type)) {
            // Approval only means the buyer clicked "pay": no money has moved.
            // Never grant a paid plan here; wait for CAPTURE.COMPLETED.
            log.debug("Ignoring informational PayPal event {}", type);
            return;
        }
        if (!CAPTURE_COMPLETED.equals(type)) {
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

    /** Delegates to an isolated transaction; the DB unique constraint is final. */
    private void provision(Long userId, String orderId) {
        provisioner.provision(userId, orderId, clock.instant());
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
