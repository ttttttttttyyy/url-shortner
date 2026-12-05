package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.analytics.entity.ClickEvent;
import com.url.shortly.links.entity.Link;
import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.links.entity.LinkStatus;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.analytics.repository.ClickEventRepository;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.moderation.repository.LinkReportRepository;
import com.url.shortly.moderation.enums.ReportStatus;
import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;

/** FR-16: admin-only routes for users, links, reports and platform metrics. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_admin;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class AdminEndpointsIntegrationTest {

    private static final String ADMIN = "/api/v1/admin";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private LinkRepository links;

    @Autowired
    private LinkReportRepository reports;

    @Autowired
    private ClickEventRepository clicks;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String adminToken;
    private String userToken;
    private Long userId;

    @BeforeEach
    void seedActors() throws Exception {
        reports.deleteAll();
        clicks.deleteAll();
        links.deleteAll();
        users.deleteAll();

        AppUser admin = new AppUser();
        admin.setEmail("admin@example.com");
        admin.setPasswordHash(passwordEncoder.encode("correct-horse"));
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(admin);

        adminToken = login("admin@example.com");
        MvcResult registered = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member@example.com\","
                                + "\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = registered.getResponse().getContentAsString();
        Number idClaim = JsonPath.read(body, "$.user.id");
        userId = idClaim.longValue();
        userToken = JsonPath.read(body, "$.accessToken");
    }

    @Test
    @DisplayName("Admin routes reject anonymous and non-admin callers")
    void adminRoutesAreProtected() throws Exception {
        mockMvc.perform(get(ADMIN + "/users")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADMIN + "/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(ADMIN + "/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An admin lists users and can disable/enable an account")
    void manageUsers() throws Exception {
        mockMvc.perform(get(ADMIN + "/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[?(@.email=='member@example.com')].role")
                        .value(org.hamcrest.Matchers.hasItem("USER")))
                .andExpect(jsonPath("$.items[?(@.email=='member@example.com')].passwordHash")
                        .doesNotExist());

        mockMvc.perform(patch(ADMIN + "/users/" + userId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());

        assertThat(users.findById(userId).orElseThrow().getStatus())
                .isEqualTo(UserStatus.DISABLED);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("An admin can block and restore a link")
    void moderateLinks() throws Exception {
        Long linkId = seedLink("moderate1", userId, LinkStatus.ACTIVE);

        mockMvc.perform(patch(ADMIN + "/links/" + linkId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk());

        assertThat(links.findById(linkId).orElseThrow().getStatus())
                .isEqualTo(LinkStatus.BLOCKED);
        mockMvc.perform(get("/moderate1"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(ADMIN + "/links/" + linkId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/moderate1"))
                .andExpect(status().isFound());
    }

    @Test
    @DisplayName("Admins cannot moderate a soft-deleted link back into the dashboard")
    void cannotResurrectSoftDeletedLink() throws Exception {
        Long linkId = seedLink("softdeleted1", userId, LinkStatus.ACTIVE);
        Link link = links.findById(linkId).orElseThrow();
        link.setStatus(LinkStatus.DELETED);
        link.setDeletedAt(Instant.now());
        links.saveAndFlush(link);

        mockMvc.perform(patch(ADMIN + "/links/" + linkId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value(org.hamcrest.Matchers.containsString("Soft-deleted")));

        Link unchanged = links.findById(linkId).orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(LinkStatus.DELETED);
        assertThat(unchanged.getDeletedAt()).isNotNull();
    }

    @Test
    @DisplayName("Admins cannot fabricate a DELETED status")
    void cannotMarkDeleted() throws Exception {
        Long linkId = seedLink("notdeleted", userId, LinkStatus.ACTIVE);

        mockMvc.perform(patch(ADMIN + "/links/" + linkId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELETED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("An admin lists and resolves reports with the actor recorded")
    void triageReports() throws Exception {
        Long linkId = seedLink("reported1", userId, LinkStatus.ACTIVE);
        LinkReport report = new LinkReport();
        report.setLinkId(linkId);
        report.setReason("spam");
        report.setReporterHash("a".repeat(64));
        reports.saveAndFlush(report);

        mockMvc.perform(get(ADMIN + "/reports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("spam"));

        mockMvc.perform(patch(ADMIN + "/reports/" + report.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("RESOLVED"))
                .andExpect(jsonPath("$.items[0].resolvedBy").isNumber());

        LinkReport updated = reports.findById(report.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(updated.getResolvedAt()).isNotNull();
        assertThat(updated.getResolvedBy()).isNotNull();

        mockMvc.perform(patch(ADMIN + "/reports/" + report.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OPEN\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Platform metrics reflect users, links, clicks and open reports")
    void metrics() throws Exception {
        Long linkId = seedLink("metrics1", userId, LinkStatus.ACTIVE);
        ClickEvent click = new ClickEvent();
        click.setLinkId(linkId);
        click.setOccurredAt(Instant.now().minus(Duration.ofHours(1)));
        click.setVisitorHash("visitor");
        clicks.saveAndFlush(click);
        LinkReport report = new LinkReport();
        report.setLinkId(linkId);
        report.setReason("phishing");
        report.setReporterHash("b".repeat(64));
        reports.saveAndFlush(report);

        mockMvc.perform(get(ADMIN + "/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(2))
                .andExpect(jsonPath("$.activeUsers").value(2))
                .andExpect(jsonPath("$.totalLinks").value(1))
                .andExpect(jsonPath("$.activeLinks").value(1))
                .andExpect(jsonPath("$.totalClicks").value(1))
                .andExpect(jsonPath("$.clicksLast30Days").value(1))
                .andExpect(jsonPath("$.openReports").value(1));
    }

    @Test
    @DisplayName("Unknown ids produce 404 problem details")
    void unknownIdsAreNotFound() throws Exception {
        mockMvc.perform(patch(ADMIN + "/users/999999/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.instance").value("/api/v1/admin/users/999999/status"));
    }

    private Long seedLink(String code, Long owner, LinkStatus status) {
        Link link = new Link();
        link.setShortCode(code);
        link.setUrl("https://example.com/" + code);
        link.setOwnerId(owner);
        link.setStatus(status);
        return links.saveAndFlush(link).getId();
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
