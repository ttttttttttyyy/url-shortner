package com.url.shortly.subscriptions.service;

import java.util.Map;

/**
 * Seam for the PayPal REST API (FR-15).
 *
 * <p>The implementation owns OAuth, HTTP and response parsing; the billing
 * service depends only on this interface, so tests need no network access.
 */
public interface PayPalClient {

    /** Creates a CAPTURE order carrying the buyer's user id as custom_id. */
    Order createOrder(String amount, String currency, String userId);

    /** Captures an approved order and returns the buyer's custom_id. */
    Capture captureOrder(String orderId);

    /** Verifies a webhook message against PayPal's signature service. */
    boolean verifyWebhook(Map<String, String> headers, String rawBody);

    record Order(String id, String approvalUrl) {
    }

    record Capture(String id, String status, String customId, String orderId) {
    }
}
