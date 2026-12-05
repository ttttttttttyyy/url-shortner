package com.url.shortly.subscriptions.dto;


import com.url.shortly.subscriptions.service.BillingService.Checkout;

/** PayPal checkout/capture result. */
public record CheckoutResponse(String orderId, String approvalUrl, String status) {

    public static CheckoutResponse from(Checkout checkout) {
        return new CheckoutResponse(
                checkout.orderId(), checkout.approvalUrl(), checkout.status());
    }
}
