package com.url.shortly.subscriptions.service;

import java.util.Map;

/** FR-15 billing flows backed by PayPal. */
public interface BillingService {

    Checkout start(Long userId);

    Checkout capture(Long userId, String orderId);

    /** Verifies the webhook and provisions the subscription it describes. */
    void handleWebhook(Map<String, String> headers, String rawBody);

    record Checkout(String orderId, String approvalUrl, String status) {
    }
}
