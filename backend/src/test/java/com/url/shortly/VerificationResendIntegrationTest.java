package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.url.shortly.identity.repository.EmailVerificationTokenRepository;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.identity.support.VerificationPurpose;
import com.url.shortly.shared.security.TokenHasher;

/** Resend behaviour is exercised with the cooldown disabled. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_resend;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.registration-attempts=1000",
        "app.mail.verification.resend-cooldown=0s"
})
class VerificationResendIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private EmailVerificationTokenRepository tokens;

    @BeforeEach
    void clearCodes() {
        AuthTestFixtures.clearCodes();
    }

    @Test
    @DisplayName("Resend invalidates the old verification code and sends a new one")
    void resendReplacesCode() throws Exception {
        register("resend@example.com");
        String first = AuthTestFixtures.codeFor("resend@example.com");

        mockMvc.perform(post("/api/v1/auth/verify-email/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\"}"))
                .andExpect(status().isAccepted());

        String second = AuthTestFixtures.codeFor("resend@example.com");
        for (int i = 0; i < 3 && second.equals(first); i++) {
            mockMvc.perform(post("/api/v1/auth/verify-email/resend")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"resend@example.com\"}"))
                    .andExpect(status().isAccepted());
            second = AuthTestFixtures.codeFor("resend@example.com");
        }
        assertThat(second).matches("\\d{6}").isNotEqualTo(first);

        var user = users.findByEmail("resend@example.com").orElseThrow();
        assertThat(tokens.findByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                user.getId(), VerificationPurpose.EMAIL_VERIFY)).hasSize(1);
        assertThat(tokens.count()).isGreaterThanOrEqualTo(2);
        assertThat(tokens.findAll())
                .extracting("codeHash")
                .contains(TokenHasher.sha256Hex(first), TokenHasher.sha256Hex(second));

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\",\"code\":\"" + first + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid verification code"));

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"resend@example.com\",\"code\":\"" + second + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Password-reset resend is generic for unknown accounts")
    void passwordResetResendIsGeneric() throws Exception {
        mockMvc.perform(post("/api/v1/auth/password-reset/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isAccepted());
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse\"}"))
                .andExpect(status().isCreated());
    }
}
