package com.url.shortly.subscriptions.service.impl;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.error.exceptions.PayPalException;
import com.url.shortly.subscriptions.service.PayPalClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * PayPal REST API v2 client.
 *
 * <p>Uses the OAuth client-credentials grant and plain {@link RestClient}
 * calls. No PayPal SDK is needed for the three endpoints this feature uses.
 */
@Component
public class PayPalRestClient implements PayPalClient {

    private static final String SANDBOX_BASE = "https://api-m.sandbox.paypal.com";
    private static final String LIVE_BASE = "https://api-m.paypal.com";
    private static final String TOKEN_PATH = "/v1/oauth2/token";
    private static final String ORDER_PATH = "/v2/checkout/orders";
    private static final String CAPTURE_PATH = "/v2/checkout/orders/%s/capture";
    private static final String WEBHOOK_VERIFY_PATH = "/v1/notifications/verify-webhook-signature";

    private final AppProperties properties;
    private final RestClient client;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired
    public PayPalRestClient(AppProperties properties, RestClient.Builder builder,
                            ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.client = builder.baseUrl(baseUrl(properties)).build();
    }

    /** Visible for tests that point at a local stub server. */
    PayPalRestClient(AppProperties properties, RestClient.Builder builder,
                     ObjectMapper objectMapper, String baseUrlOverride) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.client = builder.baseUrl(baseUrlOverride).build();
    }

    static String baseUrl(AppProperties properties) {
        AppProperties.Billing billing = properties.billing();
        if (billing == null || billing.paypal() == null || billing.paypal().live()) {
            return LIVE_BASE;
        }
        return SANDBOX_BASE;
    }

    @Override
    public Order createOrder(String amount, String currency, String userId) {
        requireBilling();
        String body = """
                {
                  "intent": "CAPTURE",
                  "purchase_units": [{
                    "amount": {"currency_code": %s, "value": %s},
                    "custom_id": %s
                  }],
                  "application_context": {
                    "return_url": %s,
                    "cancel_url": %s
                  }
                }
                """.formatted(
                        json(currency), json(amount), json(userId),
                        json(properties.baseUrl() + "/billing/return"),
                        json(properties.baseUrl() + "/billing/cancel"));

        JsonNode response = postJson(ORDER_PATH, body, token());
        String orderId = text(response, "id");
        String approvalUrl = null;
        for (JsonNode link : response.path("links")) {
            if ("approve".equals(link.path("rel").asText(""))) {
                approvalUrl = link.path("href").asText("");
            }
        }
        if (orderId == null || approvalUrl == null) {
            throw new PayPalException("PayPal order response was incomplete");
        }
        return new Order(orderId, approvalUrl);
    }

    @Override
    public Capture captureOrder(String orderId) {
        if (orderId == null || !orderId.matches("[A-Za-z0-9-]{1,64}")) {
            throw new PayPalException("Invalid PayPal order id");
        }
        JsonNode response = postJson(
                CAPTURE_PATH.formatted(orderId), "{}", token());
        JsonNode unit = response.path("purchase_units").path(0);
        JsonNode capture = unit.path("payments").path("captures").path(0);

        String relatedOrder = text(response.path("supplementary_data")
                .path("related_ids"), "order_id");
        // PayPal's capture response carries custom_id on the capture object,
        // not reliably on the purchase unit (verified against the sandbox);
        // accept either location.
        String customId = text(unit, "custom_id");
        if (customId == null) {
            customId = text(capture, "custom_id");
        }
        return new Capture(
                text(capture, "id"),
                text(response, "status"),
                customId,
                relatedOrder == null ? orderId : relatedOrder);
    }

    @Override
    public boolean verifyWebhook(Map<String, String> headers, String rawBody) {
        AppProperties.Billing billing = requireBilling();
        if (headers == null || rawBody == null || billing.paypal().webhookId() == null
                || billing.paypal().webhookId().isBlank()) {
            return false;
        }

        String body = """
                {
                  "transmission_id": %s,
                  "transmission_time": %s,
                  "cert_url": %s,
                  "auth_algo": %s,
                  "transmission_sig": %s,
                  "webhook_id": %s,
                  "webhook_event": %s
                }
                """.formatted(
                        json(headers.get("PAYPAL-TRANSMISSION-ID")),
                        json(headers.get("PAYPAL-TRANSMISSION-TIME")),
                        json(headers.get("PAYPAL-CERT-URL")),
                        json(headers.get("PAYPAL-AUTH-ALGO")),
                        json(headers.get("PAYPAL-TRANSMISSION-SIG")),
                        json(billing.paypal().webhookId()),
                        rawBody);

        JsonNode response = postJson(WEBHOOK_VERIFY_PATH, body, token());
        return "SUCCESS".equalsIgnoreCase(text(response, "verification_status"));
    }

    private String token() {
        AppProperties.Billing billing = requireBilling();
        String id = billing.paypal().clientId();
        String secret = billing.paypal().clientSecret();
        if (id == null || id.isBlank() || secret == null || secret.isBlank()) {
            throw new PayPalException("PayPal credentials are not configured");
        }
        String basic = Base64.getEncoder().encodeToString(
                (id + ":" + secret).getBytes(StandardCharsets.UTF_8));

        String body = client.post()
                .uri(TOKEN_PATH)
                .header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("grant_type=client_credentials")
                .retrieve()
                .onStatus(HttpStatusCode::isError, (request, response) -> {
                    throw new PayPalException("PayPal token request failed: " + response.getStatusCode());
                })
                .body(String.class);

        String token = text(parse(body), "access_token");
        if (token == null) {
            throw new PayPalException("PayPal token response was incomplete");
        }
        return token;
    }

    private JsonNode postJson(String path, String body, String accessToken) {
        String response = client.post()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (request, httpResponse) -> {
                    throw new PayPalException(
                            "PayPal request to " + path + " failed: " + httpResponse.getStatusCode());
                })
                .body(String.class);
        return parse(response);
    }

    private AppProperties.Billing requireBilling() {
        AppProperties.Billing billing = properties.billing();
        if (billing == null || billing.paypal() == null) {
            throw new PayPalException("Billing is not configured");
        }
        return billing;
    }

    private JsonNode parse(String body) {
        if (body == null || body.isBlank()) {
            throw new PayPalException("PayPal returned an empty response");
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            throw new PayPalException("PayPal returned an unreadable response", ex);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.asText("").isBlank()) {
            return null;
        }
        return value.asText("");
    }

    /** Minimal JSON string escaping for values inserted into request bodies. */
    private static String json(String value) {
        if (value == null) {
            return "null";
        }
        String escaped = value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
        return "\"" + escaped + "\"";
    }
}
