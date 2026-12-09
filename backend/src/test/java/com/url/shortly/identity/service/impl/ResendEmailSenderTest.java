package com.url.shortly.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.resend.Resend;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.url.shortly.identity.support.EmailMessage;
import com.url.shortly.shared.config.MailProperties;
import com.url.shortly.shared.error.exceptions.EmailDeliveryException;

/** Verifies the exact Resend SDK payload against a local stub server. */
class ResendEmailSenderTest {

    private static final String TEMPLATE_ID = "63b6de78-0442-4aa1-826c-999d7e6aa5d0";

    private HttpServer server;
    private final Map<String, String> received = new ConcurrentHashMap<>();
    private int status = 200;
    private ResendEmailSender sender;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();

        MailProperties properties = new MailProperties(
                new MailProperties.Resend("re_test_key", TEMPLATE_ID),
                new MailProperties.Verification(6, Duration.ofMinutes(5), 5,
                        Duration.ofSeconds(60)));
        Resend client = Resend.builder()
                .apiKey("re_test_key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .build();
        sender = new ResendEmailSender(properties, client);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("Sends only to plus the published template and verfication_number")
    void sendsTemplatePayload() {
        sender.send(EmailMessage.verificationCode(
                "user@example.com", TEMPLATE_ID, "123456"));

        assertThat(received.get("path")).isEqualTo("/emails");
        assertThat(received.get("auth")).isEqualTo("Bearer re_test_key");
        String body = received.get("body");
        assertThat(body)
                .contains("\"to\":[\"user@example.com\"]")
                .contains("\"id\":\"" + TEMPLATE_ID + "\"")
                .contains("\"verfication_number\":\"123456\"")
                .doesNotContain("\"html\"")
                .doesNotContain("\"text\"");
    }

    @Test
    @DisplayName("Provider errors surface as EmailDeliveryException")
    void mapsProviderErrors() {
        status = 401;

        assertThatThrownBy(() -> sender.send(
                EmailMessage.verificationCode("user@example.com", TEMPLATE_ID, "123456")))
                .isInstanceOf(EmailDeliveryException.class);
    }

    private void handle(HttpExchange exchange) throws IOException {
        received.put("path", exchange.getRequestURI().getPath());
        received.put("auth", exchange.getRequestHeaders().getFirst("Authorization"));
        received.put("body", new String(exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8));
        byte[] response = "{\"id\":\"email-1\"}".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }
}
