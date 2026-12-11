package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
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
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.subscriptions.service.PlanTierResolver;

/**
 * FR-14: eligible links show a labelled ad page before the final redirect, and
 * a click is recorded only once the visitor continues.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_ads;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.ads.enabled=true",
        "app.security.rate-limit.enabled=false"
})
class AdInterstitialIntegrationTest {

    private static final String LINKS = "/api/v1/links";
    private static final Pattern CONTINUE = Pattern.compile("\\?continue=([^\"]+)");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LinkRepository links;

    @Autowired
    private ClickEventRepository clicks;

    @MockitoBean
    private PlanTierResolver tierResolver;

    @BeforeEach
    void freeTierByDefault() {
        given(tierResolver.tierFor(any())).willReturn(PlanTier.FREE);
    }

    @Test
    @DisplayName("A guest link shows the ad page, then redirects and records one click")
    void guestLinkShowsAdThenRedirects() throws Exception {
        MvcResult created = mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/guest-ad\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = created.getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.shortCode");
        Number id = JsonPath.read(body, "$.id");

        MvcResult interstitial = mockMvc.perform(get("/" + code))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Advertisement")))
                .andExpect(content().string(containsString("data-continue-url=")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        containsString("https://example.com/guest-ad"))))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();

        assertThat(clicks.countByLinkId(id.longValue())).isZero();

        String token = continueToken(interstitial);
        mockMvc.perform(get("/" + code).param("continue", token))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        containsString("SHORTLY_AD_CONTINUE")));

        assertThat(clicks.countByLinkId(id.longValue())).isEqualTo(1);
    }

    @Test
    @DisplayName("Reloading the ad page without continuing shows the ad again")
    void reloadWithoutContinueShowsAdAgain() throws Exception {
        MvcResult created = mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/reload-ad\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String code = JsonPath.read(created.getResponse().getContentAsString(), "$.shortCode");

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/" + code))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Advertisement")))
                    .andExpect(content().string(containsString("data-continue-url=")))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
    }

    @Test
    @DisplayName("Paid links bypass the ad page entirely")
    void paidLinkBypassesAd() throws Exception {
        given(tierResolver.tierFor(any())).willReturn(PlanTier.PAID);
        String token = register("ad-paid@example.com");
        MvcResult created = mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/paid-ad-free\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = created.getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.shortCode");
        Number id = JsonPath.read(body, "$.id");

        assertThat(links.findById(id.longValue()).orElseThrow().isShowAd()).isFalse();

        mockMvc.perform(get("/" + code))
                .andExpect(status().isFound())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        assertThat(clicks.countByLinkId(id.longValue())).isEqualTo(1);
    }

    @Test
    @DisplayName("A continue token for one link does not skip another link's ad")
    void continueTokenIsLinkScoped() throws Exception {
        MvcResult first = mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/ad-one\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        MvcResult second = mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/ad-two\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        String token = continueToken(mockMvc.perform(
                        get("/" + JsonPath.read(first.getResponse().getContentAsString(), "$.shortCode")))
                .andExpect(status().isOk())
                .andReturn());
        String secondCode = JsonPath.read(second.getResponse().getContentAsString(), "$.shortCode");

        mockMvc.perform(get("/" + secondCode).param("continue", token))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Advertisement")));
    }

    private String continueToken(MvcResult interstitial) throws Exception {
        Matcher matcher = CONTINUE.matcher(interstitial.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String register(String email) throws Exception {
        MvcResult result = AuthTestFixtures.registerAndVerify(mockMvc, email);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}
