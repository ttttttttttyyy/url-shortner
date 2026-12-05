package com.url.shortly;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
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
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.service.PlanTierResolver;

/**
 * FR-19: plan quotas are enforced at creation and reported to the client.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_quotas;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.plans.free.max-links=2",
        "app.security.rate-limit.enabled=false"
})
class PlanQuotaIntegrationTest {

    private static final String LINKS = "/api/v1/links";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlanTierResolver tierResolver;

    @BeforeEach
    void freeByDefault() {
        given(tierResolver.tierFor(any())).willReturn(PlanTier.FREE);
    }

    @Test
    @DisplayName("A free account is blocked after its configured two links")
    void freeQuotaIsEnforced() throws Exception {
        String token = register("quota-free@example.com");

        createLink(token, "https://example.com/quota1");
        createLink(token, "https://example.com/quota2");

        mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/quota3\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Plan limit reached"))
                .andExpect(jsonPath("$.limit").value(2))
                .andExpect(jsonPath("$.instance").value("/api/v1/links"));

        mockMvc.perform(get("/api/v1/account/usage")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(2))
                .andExpect(jsonPath("$.limit").value(2))
                .andExpect(jsonPath("$.unlimited").value(false))
                .andExpect(jsonPath("$.remaining").value(0));
    }

    @Test
    @DisplayName("A paid account has no link-count quota")
    void paidIsUnlimited() throws Exception {
        // The tier is snapshotted into the token, so stub PAID before sign-up.
        given(tierResolver.tierFor(any())).willReturn(PlanTier.PAID);
        String token = register("quota-paid@example.com");

        for (int i = 0; i < 4; i++) {
            createLink(token, "https://example.com/paid" + i);
        }

        mockMvc.perform(get("/api/v1/account/usage")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(4))
                .andExpect(jsonPath("$.limit").value(-1))
                .andExpect(jsonPath("$.unlimited").value(true))
                .andExpect(jsonPath("$.remaining").value(-1));
    }

    @Test
    @DisplayName("Guests are governed by rate limits, not an account quota")
    void guestIsUnlimited() throws Exception {
        given(tierResolver.tierFor(any())).willReturn(PlanTier.GUEST);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post(LINKS)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://example.com/guest" + i + "\"}"))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    @DisplayName("Usage requires authentication")
    void usageRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/account/usage"))
                .andExpect(status().isUnauthorized());
    }

    private void createLink(String token, String url) throws Exception {
        mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isCreated());
    }

    private String register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}
