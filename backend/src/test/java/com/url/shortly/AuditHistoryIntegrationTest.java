package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.links.entity.Link;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.audit.repository.AuditEventRepository;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.subscriptions.service.PayPalClient;

/** FR-18: sensitive changes produce append-only actor/action/time records. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_audit;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class AuditHistoryIntegrationTest {

    private static final String AUDIT = "/api/v1/admin/audit";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private LinkRepository links;

    @Autowired
    private AuditEventRepository events;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private PayPalClient paypal;

    private String adminToken;
    private Long adminId;
    private Long userId;

    @BeforeEach
    void seedAdmin() throws Exception {
        events.deleteAll();
        links.deleteAll();
        users.deleteAll();

        AppUser admin = new AppUser();
        admin.setEmail("auditor@example.com");
        admin.setPasswordHash(passwordEncoder.encode("correct-horse"));
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        adminId = users.saveAndFlush(admin).getId();
        adminToken = login("auditor@example.com");
    }

    @Test
    @DisplayName("Registration, admin moderation and triage are audited with actors")
    void recordsAdminActions() throws Exception {
        MvcResult registered = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"audited@example.com\","
                                + "\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        Number idClaim = JsonPath.read(registered.getResponse().getContentAsString(), "$.user.id");
        userId = idClaim.longValue();

        Link link = new Link();
        link.setShortCode("auditlink");
        link.setUrl("https://example.com/auditlink");
        link.setOwnerId(userId);
        Long linkId = links.saveAndFlush(link).getId();

        mockMvc.perform(patch("/api/v1/admin/users/" + userId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/admin/links/" + linkId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action=='ACCOUNT_REGISTERED')].actorId")
                        .value(org.hamcrest.Matchers.hasItem(userId.intValue())))
                .andExpect(jsonPath("$.items[?(@.action=='USER_STATUS_CHANGED')].actorId")
                        .value(org.hamcrest.Matchers.hasItem(adminId.intValue())))
                .andExpect(jsonPath("$.items[?(@.action=='LINK_MODERATED')].targetType")
                        .value(org.hamcrest.Matchers.hasItem("LINK")))
                .andExpect(jsonPath("$.items[0].occurredAt").exists());

        assertThat(events.count()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("Plan activation and report submission are audited with a system actor")
    void recordsSystemActions() throws Exception {
        Link link = new Link();
        link.setShortCode("auditreport");
        link.setUrl("https://example.com/auditreport");
        links.saveAndFlush(link);

        mockMvc.perform(post("/api/v1/links/auditreport/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isCreated());

        String token = register("billing-audit@example.com");
        Number idClaim = JsonPath.read(mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
        Long buyerId = idClaim.longValue();

        given(paypal.captureOrder("order-audit")).willReturn(new PayPalClient.Capture(
                "capture-audit", "COMPLETED", buyerId.toString(), "order-audit"));
        mockMvc.perform(post("/api/v1/billing/capture")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"order-audit\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("action", "SUBSCRIPTION_ACTIVATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].actorId").doesNotExist());

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("action", "REPORT_SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                // Same vocabulary as RESOLVED so targetType=REPORT finds both.
                .andExpect(jsonPath("$.items[0].targetType").value("REPORT"));

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("targetType", "REPORT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action=='REPORT_SUBMITTED')]").exists());
    }

    @Test
    @DisplayName("The audit log is admin-only, filterable and append-only")
    void auditEndpointIsProtectedAndReadOnly() throws Exception {
        String token = register("non-admin-audit@example.com");

        mockMvc.perform(get(AUDIT)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("action", "NO_SUCH_ACTION"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("targetType", "LINK"))
                .andExpect(status().isOk());

        long before = events.count();
        mockMvc.perform(delete(AUDIT + "/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().is4xxClientError());
        assertThat(events.count()).isEqualTo(before);
    }

    private String register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}
