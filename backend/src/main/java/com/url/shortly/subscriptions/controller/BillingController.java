package com.url.shortly.subscriptions.controller;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.shared.security.CallerContext;
import com.url.shortly.shared.security.CallerResolver;
import com.url.shortly.subscriptions.dto.CaptureRequest;
import com.url.shortly.subscriptions.dto.CheckoutResponse;
import com.url.shortly.subscriptions.dto.PlanInfoResponse;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.subscriptions.service.BillingService;
import com.url.shortly.shared.error.exceptions.AccountUnavailableException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;

/** FR-15: PayPal billing endpoints. */
@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final BillingService billing;
    private final CallerResolver callerResolver;
    private final AppProperties properties;

    public BillingController(BillingService billing, CallerResolver callerResolver,
                             AppProperties properties) {
        this.billing = billing;
        this.callerResolver = callerResolver;
        this.properties = properties;
    }

    @Operation(summary = "List plans", description = "Public plan catalogue and PayPal price.")
    @GetMapping("/plans")
    public ResponseEntity<PlanInfoResponse> plans() {
        AppProperties.Billing config = properties.billing();
        String amount = config == null ? "9.99" : config.paidPriceAmount();
        String currency = config == null ? "USD" : config.paidPriceCurrency();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PlanInfoResponse.from(amount, currency));
    }

    @Operation(summary = "Start PayPal checkout",
            description = "Creates a CAPTURE order and returns its approval URL.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Order created"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "502", description = "PayPal unavailable")
    })
    @PostMapping("/checkout")
    public ResponseEntity<CheckoutResponse> checkout() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(CheckoutResponse.from(billing.start(authenticatedUserId())));
    }

    @Operation(summary = "Capture a PayPal order",
            description = "Captures an approved order and activates the paid plan.")
    @PostMapping("/capture")
    public ResponseEntity<CheckoutResponse> capture(@Valid @RequestBody CaptureRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(CheckoutResponse.from(
                        billing.capture(authenticatedUserId(), request.orderId())));
    }

    /**
     * PayPal webhook. Only POST is accepted; the signature is verified before
     * any subscription is provisioned.
     */
    @Operation(summary = "PayPal webhook", description = "Verifies and applies PayPal events.")
    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(@RequestHeader Map<String, String> headers,
                                        @RequestBody String rawBody) {
        Map<String, String> paypalHeaders = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.forEach((key, value) -> paypalHeaders.put(key.toUpperCase(Locale.ROOT), value));
        billing.handleWebhook(paypalHeaders, rawBody);
        return ResponseEntity.noContent().build();
    }

    private Long authenticatedUserId() {
        CallerContext caller = callerResolver.current();
        if (caller == null || caller.userId() == null) {
            throw new AccountUnavailableException();
        }
        return caller.userId();
    }
}
