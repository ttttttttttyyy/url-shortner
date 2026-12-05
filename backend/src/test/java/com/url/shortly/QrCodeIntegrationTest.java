package com.url.shortly;


import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

/** FR-11: owned links produce a real PNG built from the configured short URL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_qr;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.enabled=false"
})
class QrCodeIntegrationTest {

    private static final String LINKS = "/api/v1/links";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("An owner downloads a PNG QR code for their link")
    void ownerGetsQrPng() throws Exception {
        String token = register("qr-owner@example.com");
        MvcResult created = mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/qr-target\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        Number linkId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        MvcResult response = mockMvc.perform(get(LINKS + "/" + linkId + "/qr")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString(".png")))
                .andReturn();

        byte[] image = response.getResponse().getContentAsByteArray();
        assertThat(image).hasSizeGreaterThan(100);
        assertThat(image).startsWith(0x89, 'P', 'N', 'G');
    }

    @Test
    @DisplayName("QR generation requires authentication and ownership")
    void qrIsOwnerScoped() throws Exception {
        String ownerToken = register("qr-scope-owner@example.com");
        MvcResult created = mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/qr-scoped\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        Number linkId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get(LINKS + "/" + linkId + "/qr"))
                .andExpect(status().isUnauthorized());

        String otherToken = register("qr-scope-other@example.com");
        mockMvc.perform(get(LINKS + "/" + linkId + "/qr")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Link not found"));
    }

    @Test
    @DisplayName("A hostile Host header does not affect QR generation")
    void qrIgnoresRequestHost() throws Exception {
        String token = register("qr-base@example.com");
        MvcResult created = mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/qr-base\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        Number linkId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        // ShortUrlBuilder uses app.base-url; a forged Host must still yield a PNG.
        mockMvc.perform(get(LINKS + "/" + linkId + "/qr")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(HttpHeaders.HOST, "evil.example"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));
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
