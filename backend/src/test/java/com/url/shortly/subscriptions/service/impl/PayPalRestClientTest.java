package com.url.shortly.subscriptions.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.subscriptions.service.PayPalClient;

import tools.jackson.databind.ObjectMapper;

/** FR-15: exercises the real PayPal REST client against a local stub server. */
class PayPalRestClientTest {

    private HttpServer server;
    private final Map<String, String> received = new ConcurrentHashMap<>();
    private PayPalRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();

        AppProperties properties = new AppProperties(
                "https://sho.rt", null, null, null, null, null, null,
                new AppProperties.Billing(
                        new AppProperties.Billing.PayPal("sandbox", "client", "secret", "webhook-1"),
                        "9.99", "USD"));
        client = new PayPalRestClient(properties, RestClient.builder(), new ObjectMapper(),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("Order creation uses the OAuth token and carries price and custom_id")
    void createsOrder() {
        PayPalClient.Order order = client.createOrder("9.99", "USD", "7");

        assertThat(order.id()).isEqualTo("order-1");
        assertThat(order.approvalUrl()).isEqualTo("https://paypal.test/approve");
        assertThat(received.get("token-auth")).startsWith("Basic ");
        assertThat(received.get("order-auth")).isEqualTo("Bearer test-token");
        assertThat(received.get("order-body")).contains("\"custom_id\": \"7\"")
                .contains("\"value\": \"9.99\"")
                .contains("\"currency_code\": \"USD\"");
    }

    @Test
    @DisplayName("Capture returns the buyer id and related order id")
    void capturesOrder() {
        PayPalClient.Capture capture = client.captureOrder("order-1");

        assertThat(capture.status()).isEqualTo("COMPLETED");
        assertThat(capture.customId()).isEqualTo("7");
        assertThat(capture.orderId()).isEqualTo("order-1");
        assertThat(capture.id()).isEqualTo("capture-1");
    }

    @Test
    @DisplayName("Webhook verification maps SUCCESS to true")
    void verifiesWebhook() {
        assertThat(client.verifyWebhook(
                Map.of("PAYPAL-TRANSMISSION-ID", "t1"), "{\"event_type\":\"TEST\"}"))
                .isTrue();
        assertThat(received.get("verify-body")).contains("\"webhook_id\": \"webhook-1\"");
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String auth = exchange.getRequestHeaders().getFirst("Authorization");

        String response;
        switch (path) {
            case "/v1/oauth2/token" -> {
                received.put("token-auth", auth == null ? "" : auth);
                response = "{\"access_token\":\"test-token\"}";
            }
            case "/v2/checkout/orders" -> {
                received.put("order-auth", auth == null ? "" : auth);
                received.put("order-body", body);
                response = """
                        {"id":"order-1","links":[{"rel":"approve",
                         "href":"https://paypal.test/approve"}]}
                        """;
            }
            case "/v2/checkout/orders/order-1/capture" ->
                    // Real capture responses put custom_id on the capture
                    // object, not on the purchase unit (verified in sandbox).
                    response = """
                            {"status":"COMPLETED","purchase_units":[{
                             "payments":{"captures":[{"id":"capture-1","status":"COMPLETED","custom_id":"7"}]}}],
                             "supplementary_data":{"related_ids":{"order_id":"order-1"}}}
                            """;
            case "/v1/notifications/verify-webhook-signature" -> {
                received.put("verify-body", body);
                response = "{\"verification_status\":\"SUCCESS\"}";
            }
            default -> {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
        }

        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
