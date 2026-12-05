package com.url.shortly;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.url.shortly.subscriptions.entity.Subscription;
import com.url.shortly.subscriptions.repository.SubscriptionRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.enums.SubscriptionStatus;

/**
 * FR-15: the active subscription drives the tier claim, the profile, the plan
 * endpoint and feature entitlements.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_plans;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class PlanEndpointIntegrationTest {

    private static final String PLAN = "/api/v1/account/plan";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SubscriptionRepository subscriptions;

    @Test
    @DisplayName("An account without a subscription is FREE with free entitlements")
    void freeByDefault() throws Exception {
        String token = register("plan-free@example.com").token();

        mockMvc.perform(get(PLAN).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.entitlements.maxLinks").value(100))
                .andExpect(jsonPath("$.entitlements.customAliases").value(false))
                .andExpect(jsonPath("$.entitlements.advancedAnalytics").value(false))
                .andExpect(jsonPath("$.entitlements.passwordProtection").value(false))
                .andExpect(jsonPath("$.entitlements.adFreeRedirects").value(false));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planTier").value("FREE"));
    }

    @Test
    @DisplayName("An active PAID subscription upgrades the next token and grants paid features")
    void paidSubscriptionGrantsFeatures() throws Exception {
        Registered account = register("plan-paid@example.com");
        subscribe(account.id(), PlanTier.PAID, SubscriptionStatus.ACTIVE, null);

        // The plan endpoint resolves live from the database.
        mockMvc.perform(get(PLAN).header(HttpHeaders.AUTHORIZATION, "Bearer " + account.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PAID"));

        // Feature checks use the signed claim, so the old token still has FREE
        // entitlements until sign-in/refresh mints a new one.
        mockMvc.perform(post("/api/v1/links")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/stale-token\","
                                + "\"alias\":\"stale-alias\"}"))
                .andExpect(status().isForbidden());

        String paidToken = login("plan-paid@example.com");
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + paidToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planTier").value("PAID"));
        mockMvc.perform(get(PLAN).header(HttpHeaders.AUTHORIZATION, "Bearer " + paidToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PAID"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.entitlements.maxLinks").value(-1))
                .andExpect(jsonPath("$.entitlements.customAliases").value(true))
                .andExpect(jsonPath("$.entitlements.advancedAnalytics").value(true))
                .andExpect(jsonPath("$.entitlements.passwordProtection").value(true))
                .andExpect(jsonPath("$.entitlements.adFreeRedirects").value(true));

        MvcResult created = mockMvc.perform(post("/api/v1/links")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + paidToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/paid-plan\","
                                + "\"alias\":\"plan-alias\","
                                + "\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customAlias").value(true))
                .andReturn();
        Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        String code = JsonPath.read(created.getResponse().getContentAsString(), "$.shortCode");

        mockMvc.perform(get("/api/v1/links/" + id + "/analytics/advanced")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + paidToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/" + code))
                .andExpect(status().isUnauthorized()); // password gate, ad-free paid link
    }

    @Test
    @DisplayName("Canceled and expired subscriptions do not grant a paid plan")
    void inactiveSubscriptionsAreIgnored() throws Exception {
        Registered canceled = register("plan-canceled@example.com");
        subscribe(canceled.id(), PlanTier.PAID, SubscriptionStatus.CANCELED, null);
        String canceledToken = login("plan-canceled@example.com");
        mockMvc.perform(get(PLAN).header(HttpHeaders.AUTHORIZATION, "Bearer " + canceledToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.active").value(false));

        Registered expired = register("plan-expired@example.com");
        subscribe(expired.id(), PlanTier.PAID, SubscriptionStatus.ACTIVE,
                Instant.now().minus(Duration.ofMinutes(1)));
        String expiredToken = login("plan-expired@example.com");
        mockMvc.perform(get(PLAN).header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("The plan endpoint requires authentication")
    void planRequiresAuthentication() throws Exception {
        mockMvc.perform(get(PLAN)).andExpect(status().isUnauthorized());
    }

    private void subscribe(Long userId, PlanTier tier, SubscriptionStatus status, Instant endsAt) {
        Subscription subscription = new Subscription();
        subscription.setUserId(userId);
        subscription.setPlanCode(tier);
        subscription.setStatus(status);
        subscription.setStartedAt(Instant.now().minus(Duration.ofMinutes(5)));
        subscription.setEndsAt(endsAt);
        subscription.setProvider("test");
        subscription.setExternalReference("sub-" + userId);
        subscriptions.saveAndFlush(subscription);
    }

    private Registered register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return toRegistered(result);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static Registered toRegistered(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.user.id");
        return new Registered(id.longValue(), JsonPath.read(body, "$.accessToken"));
    }

    private record Registered(Long id, String token) {
    }
}
