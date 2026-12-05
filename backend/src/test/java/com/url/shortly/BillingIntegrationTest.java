package com.url.shortly;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.url.shortly.subscriptions.service.PayPalClient;

/**
 * FR-15 billing endpoints: public plan info/webhook, authenticated checkout
 * and capture, and plan activation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_billing;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class BillingIntegrationTest {

    private static final String BILLING = "/api/v1/billing";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PayPalClient paypal;

    @BeforeEach
    void paypalDefaults() {
        given(paypal.createOrder(anyString(), anyString(), anyString()))
                .willReturn(new PayPalClient.Order("order-1", "https://paypal.test/approve"));
        given(paypal.verifyWebhook(anyMap(), anyString())).willReturn(true);
    }

    @Test
    @DisplayName("The plan catalogue is public and shows the configured PayPal price")
    void plansArePublic() throws Exception {
        mockMvc.perform(get(BILLING + "/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plans[0].plan").value("FREE"))
                .andExpect(jsonPath("$.plans[1].plan").value("PAID"))
                .andExpect(jsonPath("$.plans[1].amount").value("9.99"))
                .andExpect(jsonPath("$.plans[1].currency").value("USD"));
    }

    @Test
    @DisplayName("Checkout needs authentication; capture activates the paid plan")
    void checkoutAndCapture() throws Exception {
        mockMvc.perform(post(BILLING + "/checkout"))
                .andExpect(status().isUnauthorized());

        String token = register("billing-checkout@example.com");
        MvcResult checkout = mockMvc.perform(post(BILLING + "/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("order-1"))
                .andExpect(jsonPath("$.approvalUrl").value("https://paypal.test/approve"))
                .andReturn();
        JsonPath.read(checkout.getResponse().getContentAsString(), "$.orderId");

        given(paypal.captureOrder("order-1")).willReturn(new PayPalClient.Capture(
                "capture-1", "COMPLETED", userId(token).toString(), "order-1"));

        mockMvc.perform(post(BILLING + "/capture")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"order-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/account/plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PAID"))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planTier").value("PAID"));
    }

    @Test
    @DisplayName("A verified PayPal webhook provisions a plan without authentication")
    void webhookProvisionsPlan() throws Exception {
        String token = register("billing-webhook@example.com");
        Long userId = userId(token);
        String body = """
                {"event_type":"PAYMENT.CAPTURE.COMPLETED","resource":{
                  "id":"capture-2","custom_id":"%d",
                  "supplementary_data":{"related_ids":{"order_id":"order-2"}}}}
                """.formatted(userId);

        mockMvc.perform(post(BILLING + "/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/account/plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PAID"));
    }

    @Test
    @DisplayName("An unverified webhook is refused with 502 and changes nothing")
    void unverifiedWebhookIsRefused() throws Exception {
        String token = register("billing-unverified@example.com");
        given(paypal.verifyWebhook(anyMap(), anyString())).willReturn(false);

        mockMvc.perform(post(BILLING + "/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.title").value("Payment provider unavailable"));

        mockMvc.perform(get("/api/v1/account/plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"));
    }

    @Test
    @DisplayName("Capture requires authentication and a valid order id")
    void captureValidation() throws Exception {
        mockMvc.perform(post(BILLING + "/capture")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"order-1\"}"))
                .andExpect(status().isUnauthorized());

        String token = register("billing-capture-validation@example.com");
        mockMvc.perform(post(BILLING + "/capture")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"bad id!\"}"))
                .andExpect(status().isBadRequest());
    }

    private String register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private Long userId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }
}
