package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.url.shortly.identity.service.impl.LocalEmailSender;

/**
 * Shared test helper for the FR-05 flow: register, read the locally captured
 * code and verify. The returned response has the same shape registration used
 * to have before email verification, so feature tests can focus on their own
 * behaviour.
 */
public final class AuthTestFixtures {

    private static final String DEFAULT_PASSWORD = "correct-horse";

    private AuthTestFixtures() {
    }

    public static MvcResult registerAndVerify(MockMvc mvc, String email) throws Exception {
        return registerAndVerify(mvc, email, DEFAULT_PASSWORD, null);
    }

    public static MvcResult registerAndVerify(MockMvc mvc, String email, String password)
            throws Exception {
        return registerAndVerify(mvc, email, password, null);
    }

    public static MvcResult registerAndVerify(MockMvc mvc, String email, String password,
                                              String displayName) throws Exception {
        String normalized = normalize(email);
        LocalEmailSender.clear(normalized);

        String name = displayName == null ? "" : ",\"displayName\":\"" + displayName + "\"";
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\""
                                + password + "\"" + name + "}"))
                .andExpect(status().isCreated());

        String code = LocalEmailSender.lastCode(normalized);
        assertThat(code).as("a verification code should have been issued for %s", normalized)
                .isNotNull();

        return mvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + normalized + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
    }

    /** Reads the most recent code mailed to an address (verification or change). */
    public static String codeFor(String email) {
        String code = LocalEmailSender.lastCode(normalize(email));
        assertThat(code).as("no code captured for %s", email).isNotNull();
        return code;
    }

    public static void clearCodes() {
        LocalEmailSender.clearAll();
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
