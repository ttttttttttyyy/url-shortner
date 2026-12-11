package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.url.shortly.analytics.repository.ClickEventRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.service.PlanTierResolver;

/**
 * Local-only experiment: the interstitial renders Google's public GPT test ad
 * unit. No test makes an outbound request; only the served HTML is checked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_gpt_ad;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.ads.enabled=true",
        "app.ads.interstitial.provider=gpt-test",
        "app.security.rate-limit.enabled=false"
})
class GptTestAdInterstitialIntegrationTest {

    private static final String LINKS = "/api/v1/links";
    private static final String DESTINATION = "https://example.com/gpt-ad";
    private static final Pattern CONTINUE = Pattern.compile("\\?continue=([^\"]+)");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClickEventRepository clicks;

    @MockitoBean
    private PlanTierResolver tierResolver;

    @BeforeEach
    void freeTierByDefault() {
        given(tierResolver.tierFor(any())).willReturn(PlanTier.FREE);
    }

    @Test
    @DisplayName("GPT test ad renders in the interstitial and Continue still redirects")
    void gptTestAdRendersThenRedirects() throws Exception {
        MvcResult created = mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + DESTINATION + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = created.getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.shortCode");
        Number id = JsonPath.read(body, "$.id");

        MvcResult interstitial = mockMvc.perform(get("/" + code))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Advertisement")))
                .andExpect(content().string(containsString(
                        "https://securepubads.g.doubleclick.net/tag/js/gpt.js")))
                .andExpect(content().string(containsString("/6355419/Travel/Europe/France/Paris")))
                .andExpect(content().string(containsString("class=\"stage\"")))
                .andExpect(content().string(containsString("id=\"shortly-gpt-ad-1\"")))
                .andExpect(content().string(containsString("id=\"shortly-countdown\"")))
                .andExpect(content().string(containsString("id=\"shortly-continue-slot\"")))
                .andExpect(content().string(containsString("data-continue-url=")))
                .andExpect(content().string(not(containsString(DESTINATION))))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();

        String page = interstitial.getResponse().getContentAsString();
        assertThat(occurrences(page, "id=\"shortly-gpt-ad-")).isEqualTo(5);
        assertThat(occurrences(page, "googletag.defineSlot")).isEqualTo(5);
        assertThat(occurrences(page, "googletag.display")).isEqualTo(5);
        assertThat(clicks.countByLinkId(id.longValue())).isZero();

        Matcher matcher = CONTINUE.matcher(page);
        assertThat(matcher.find()).isTrue();
        mockMvc.perform(get("/" + code).param("continue", matcher.group(1)))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        containsString("SHORTLY_AD_CONTINUE")));

        assertThat(clicks.countByLinkId(id.longValue())).isEqualTo(1);
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) != -1) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
