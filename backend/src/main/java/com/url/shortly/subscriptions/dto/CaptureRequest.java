package com.url.shortly.subscriptions.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Body for completing an approved PayPal order. */
public record CaptureRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,64}") String orderId) {
}
