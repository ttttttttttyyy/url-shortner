package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.url.shortly.links.entity.Link;
import com.url.shortly.moderation.entity.LinkReport;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.moderation.repository.LinkReportRepository;
import com.url.shortly.shared.domain.ReportStatus;
import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;

/** FR-17: public reporting, privacy and admin visibility. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_reports;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class ReportSubmissionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LinkRepository links;

    @Autowired
    private LinkReportRepository reports;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("A visitor reports a link anonymously; the report is OPEN and stores only a hash")
    void visitorCanReportLink() throws Exception {
        String code = seedLink("reportme1");

        MvcResult result = mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Phishing\",\"details\":\"Looks fake\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.reportId").isNumber())
                .andReturn();

        Long reportId = ((Number) JsonPath.read(
                result.getResponse().getContentAsString(), "$.reportId")).longValue();
        LinkReport report = reports.findById(reportId).orElseThrow();
        assertThat(report.getReason()).isEqualTo("phishing");
        assertThat(report.getDetails()).isEqualTo("Looks fake");
        assertThat(report.getStatus()).isEqualTo(ReportStatus.OPEN);
        assertThat(report.getReporterHash()).hasSize(64).doesNotContain("127.0.0.1");
    }

    @Test
    @DisplayName("A repeat report from the same visitor is accepted without a duplicate row")
    void duplicateReportIsIdempotent() throws Exception {
        String code = seedLink("reportme2");
        String body = "{\"reason\":\"spam\"}";

        Long linkId = links.findByShortCode(code).orElseThrow().getId();
        long before = reports.findAll().stream()
                .filter(report -> report.getLinkId().equals(linkId)).count();

        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_REPORTED"));
        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        long after = reports.findAll().stream()
                .filter(report -> report.getLinkId().equals(linkId)).count();
        assertThat(after - before).isEqualTo(1);
    }

    @Test
    @DisplayName("Invalid reasons, details, unknown codes and malformed bodies are rejected")
    void invalidSubmissionsAreRejected() throws Exception {
        String code = seedLink("reportme3");

        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"not-a-reason\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Invalid report"));

        String longDetails = "x".repeat(1001);
        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\",\"details\":\"" + longDetails + "\"}"))
                // The DTO's @Size rejects this before the service is called.
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/links/unknowncode/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Submitted reports appear in the administrator's list")
    void reportsAreVisibleToAdmins() throws Exception {
        String code = seedLink("reportme4");
        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"malware\"}"))
                .andExpect(status().isCreated());

        AppUser admin = new AppUser();
        admin.setEmail("admin-reports@example.com");
        admin.setPasswordHash(passwordEncoder.encode("correct-horse"));
        admin.setEmailVerifiedAt(java.time.Instant.now());
        admin.setRole(UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(admin);

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin-reports@example.com\","
                                + "\"password\":\"correct-horse\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");

        mockMvc.perform(get("/api/v1/admin/reports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.reason=='malware')].status")
                        .value(hasItem("OPEN")))
                .andExpect(jsonPath("$.items[0].reporterHash").doesNotExist());
    }

    @Test
    @DisplayName("Report submission needs no bearer token")
    void reportIsPublic() throws Exception {
        String code = seedLink("reportme5");

        mockMvc.perform(post("/api/v1/links/" + code + "/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"abuse\"}"))
                .andExpect(status().isCreated());
    }

    private String seedLink(String code) {
        Link link = new Link();
        link.setShortCode(code);
        link.setUrl("https://example.com/" + code);
        links.saveAndFlush(link);
        return code;
    }
}
