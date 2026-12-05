package com.url.shortly.subscriptions.dto;

import java.util.List;

import com.url.shortly.shared.domain.PlanTier;

/** Public catalogue of available plans and the PayPal checkout price. */
public record PlanInfoResponse(List<Plan> plans) {

    public record Plan(PlanTier plan, String amount, String currency,
                       List<String> features) {
    }

    public static PlanInfoResponse from(String amount, String currency) {
        return new PlanInfoResponse(List.of(
                new Plan(PlanTier.FREE, "0", currency, List.of(
                        "Automatic short links",
                        "Dashboard and basic analytics",
                        "Ad-supported redirects")),
                new Plan(PlanTier.PAID, amount, currency, List.of(
                        "Custom aliases",
                        "Advanced analytics",
                        "Password-protected links",
                        "Ad-free redirects"))));
    }
}
