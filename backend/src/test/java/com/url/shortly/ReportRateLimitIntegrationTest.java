package com.url.shortly;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.url.shortly.links.entity.Link;
import com.url.shortly.links.repository.LinkRepository;

/** FR-17: report submissions are throttled per client address. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_report_limits;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.report-attempts=2",
        "app.security.rate-limit.registration-attempts=1000",
        "app.security.rate-limit.login-attempts=1000"
})
class ReportRateLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LinkRepository links;

    @Test
    @DisplayName("A third report attempt from one address is throttled with 429")
    void reportsAreLimited() throws Exception {
        Link link = new Link();
        link.setShortCode("limitreport");
        link.setUrl("https://example.com/limitreport");
        links.saveAndFlush(link);

        // First submission is stored; the second is an idempotent duplicate.
        mockMvc.perform(post("/api/v1/links/limitreport/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/links/limitreport/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/links/limitreport/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", containsString("")))
                .andExpect(jsonPath("$.policy").value("link-report"));
    }
}
