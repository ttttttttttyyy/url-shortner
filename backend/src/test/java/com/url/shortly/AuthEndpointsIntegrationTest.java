package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.identity.entity.AuthSession;
import com.url.shortly.identity.entity.EmailVerificationToken;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.identity.repository.AuthSessionRepository;
import com.url.shortly.identity.repository.EmailVerificationTokenRepository;
import com.url.shortly.identity.support.VerificationPurpose;
import com.url.shortly.links.entity.Link;
import com.url.shortly.links.repository.LinkRepository;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.shared.security.TokenHasher;

import jakarta.servlet.http.Cookie;

/**
 * FR-05 end-to-end contract for authentication, verification and account
 * settings.
 *
 * <p>Rate limits are raised for this class so functional assertions are never
 * masked by throttling; the limits themselves are covered by
 * {@code AuthRateLimitIntegrationTest}. The datasource name is unique so this
 * context never shares tables with other integration suites.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:shortly_auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.security.rate-limit.registration-attempts=1000",
        "app.security.rate-limit.login-ip-attempts=1000",
        "app.security.rate-limit.login-attempts=1000"
})
class AuthEndpointsIntegrationTest {

    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String VERIFY = "/api/v1/auth/verify-email";
    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String ME = "/api/v1/auth/me";
    private static final String LINKS = "/api/v1/links";
    private static final String REFRESH_COOKIE = "SHORTLY_REFRESH";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private AuthSessionRepository sessions;

    @Autowired
    private EmailVerificationTokenRepository tokens;

    @Autowired
    private LinkRepository links;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void clearCapturedCodes() {
        AuthTestFixtures.clearCodes();
    }

    @Test
    @DisplayName("Registration creates an unverified account, mails a hashed code and grants no session")
    void registrationCreatesUnverifiedAccount() throws Exception {
        long sessionsBefore = sessions.count();
        MvcResult result = mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Alice@Example.com", "correct-horse", "Alice")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn();

        AppUser user = users.findByEmail("alice@example.com").orElseThrow();
        assertThat(user.getEmailVerifiedAt()).isNull();
        assertThat(user.getDisplayName()).isEqualTo("Alice");
        assertThat(passwordEncoder.matches("correct-horse", user.getPasswordHash())).isTrue();
        assertThat(sessions.count()).isEqualTo(sessionsBefore);

        String code = AuthTestFixtures.codeFor("alice@example.com");
        assertThat(code).matches("\\d{6}");
        List<EmailVerificationToken> active = tokens
                .findByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                        user.getId(), VerificationPurpose.EMAIL_VERIFY);
        assertThat(active).hasSize(1);
        assertThat(active.get(0).getCodeHash()).isEqualTo(TokenHasher.sha256Hex(code));
        assertThat(active.get(0).getCodeHash()).isNotEqualTo(code);
        assertThat(active.get(0).getEmail()).isEqualTo("alice@example.com");
        assertThat(active.get(0).getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    @DisplayName("Login is blocked until verification, then verification issues a session")
    void verificationUnlocksLoginAndIssuesSession() throws Exception {
        mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("verify@example.com", "correct-horse", null)))
                .andExpect(status().isCreated());
        AppUser user = users.findByEmail("verify@example.com").orElseThrow();

        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("verify@example.com", "correct-horse")))
                .andExpect(status().isUnauthorized());

        String code = AuthTestFixtures.codeFor("verify@example.com");
        mockMvc.perform(post(VERIFY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyJson("verify@example.com", differentFrom(code))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid verification code"));

        MvcResult verified = mockMvc.perform(post(VERIFY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyJson("verify@example.com", code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.emailVerified").value(true))
                .andReturn();

        String setCookie = verified.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains(REFRESH_COOKIE + "=")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=604800")
                .doesNotContain("Domain=")
                .doesNotContain("Secure");
        assertThat(jwtDecoder.decode(accessToken(verified)).getSubject())
                .isEqualTo(user.getId().toString());
        assertThat(tokens.findByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                user.getId(), VerificationPurpose.EMAIL_VERIFY)).isEmpty();

        MvcResult login = mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("verify@example.com", "correct-horse")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(true))
                .andReturn();
        assertThat(accessToken(login)).isNotBlank();
        assertThat(refreshToken(login)).isNotBlank();
    }

    @Test
    @DisplayName("Five wrong codes burn the code; codes from another flow are rejected")
    void wrongCodesAreLimitedAndIsolated() throws Exception {
        MvcResult registration = register("attempts@example.com");
        AppUser user = users.findByEmail("attempts@example.com").orElseThrow();
        String emailCode = AuthTestFixtures.codeFor("attempts@example.com");

        // A password-reset code cannot verify an email.
        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"attempts@example.com\"}"))
                .andExpect(status().isAccepted());
        String resetCode = AuthTestFixtures.codeFor("attempts@example.com");
        mockMvc.perform(post(VERIFY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyJson("attempts@example.com", resetCode)))
                .andExpect(status().isBadRequest());

        String wrongCode = differentFrom(emailCode);
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post(VERIFY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(verifyJson("attempts@example.com", wrongCode)))
                    .andExpect(status().isBadRequest());
        }
        // Even the correct code is now dead.
        mockMvc.perform(post(VERIFY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyJson("attempts@example.com", emailCode)))
                .andExpect(status().isBadRequest());
        assertThat(tokens.findByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                user.getId(), VerificationPurpose.EMAIL_VERIFY)).isEmpty();
        assertThat(accessToken(registration)).isNotBlank();
    }

    @Test
    @DisplayName("Duplicate registration is rejected case-insensitively with 409")
    void duplicateEmailIsRejected() throws Exception {
        register("duplicate@example.com");

        mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("DUPLICATE@Example.Com", "correct-horse", null)))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.title").value("Email already registered"));

        assertThat(users.findByEmail("duplicate@example.com")).isPresent();
    }

    @Test
    @DisplayName("A password above bcrypt's 72-byte input limit is rejected")
    void overlongPasswordIsRejected() throws Exception {
        String password = "é".repeat(40);

        mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("long-password@example.com", password, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid password"))
                .andExpect(jsonPath("$.detail").value(containsString("72 bytes")));

        assertThat(users.findByEmail("long-password@example.com")).isEmpty();
    }

    @Test
    @DisplayName("Wrong credentials stay generic and cannot be distinguished")
    void loginFailsGenerically() throws Exception {
        register("login@example.com");

        MvcResult wrongPassword = mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("login@example.com", "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Bearer")))
                .andReturn();

        MvcResult unknownEmail = mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("nobody@example.com", "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(wrongPassword.getResponse().getContentAsString())
                .isEqualTo(unknownEmail.getResponse().getContentAsString());
        assertThat(wrongPassword.getResponse().getContentAsString())
                .contains("Email or password is incorrect.");
    }

    @Test
    @DisplayName("The profile endpoint requires a valid bearer token and exposes pendingEmail")
    void profileRequiresAuthentication() throws Exception {
        mockMvc.perform(get(ME))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Bearer")))
                .andExpect(jsonPath("$.title").value("Authentication required"));

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"));

        MvcResult registration = register("profile@example.com");
        mockMvc.perform(get(ME)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(registration)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.email").value("profile@example.com"))
                .andExpect(jsonPath("$.displayName").doesNotExist())
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.planTier").value("FREE"))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist());
    }

    @Test
    @DisplayName("Refresh rotates the token, and reuse revokes the whole family")
    void refreshRotatesAndDetectsReuse() throws Exception {
        MvcResult registration = register("rotate@example.com");
        String firstToken = refreshToken(registration);

        MvcResult refreshed = mockMvc.perform(post(REFRESH)
                        .cookie(new Cookie(REFRESH_COOKIE, firstToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();
        String secondToken = refreshToken(refreshed);

        assertThat(secondToken).isNotEqualTo(firstToken);

        AuthSession firstSession = session(firstToken);
        AuthSession secondSession = session(secondToken);
        assertThat(firstSession.getRevokedAt()).isNotNull();
        assertThat(secondSession.getRevokedAt()).isNull();
        assertThat(secondSession.getFamilyId()).isEqualTo(firstSession.getFamilyId());

        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, firstToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")))
                .andExpect(jsonPath("$.title").value("Invalid session"));

        assertThat(session(secondToken).getRevokedAt()).isNotNull();

        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, secondToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("An expired refresh session is rejected and marked revoked")
    void expiredRefreshSessionIsRejected() throws Exception {
        MvcResult registration = register("expired@example.com");
        String rawToken = refreshToken(registration);

        AuthSession session = session(rawToken);
        session.setExpiresAt(Instant.now().minusSeconds(60));
        sessions.saveAndFlush(session);

        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, rawToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid session"));

        assertThat(session(rawToken).getRevokedAt()).isNotNull();
    }

    @Test
    @DisplayName("A missing refresh cookie is rejected without creating state")
    void missingRefreshCookieIsRejected() throws Exception {
        long before = sessions.count();

        mockMvc.perform(post(REFRESH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid session"));

        assertThat(sessions.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("Logout revokes the session, clears the cookie and is idempotent")
    void logoutRevokesSession() throws Exception {
        MvcResult registration = register("logout@example.com");
        String rawToken = refreshToken(registration);
        String bearer = accessToken(registration);

        mockMvc.perform(post(LOGOUT).cookie(new Cookie(REFRESH_COOKIE, rawToken)))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/api/v1/auth")));

        assertThat(session(rawToken).getRevokedAt()).isNotNull();

        mockMvc.perform(post(LOGOUT).cookie(new Cookie(REFRESH_COOKIE, rawToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, rawToken)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("CORS preflight accepts only configured origins")
    void corsPreflightUsesAllowList() throws Exception {
        mockMvc.perform(options(LOGIN)
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));

        mockMvc.perform(options(LOGIN)
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An invalid bearer token is rejected even on a public endpoint")
    void invalidTokenDoesNotSilentlyDegradeToGuest() throws Exception {
        mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer tampered.token.value")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/guest\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"));
    }

    @Test
    @DisplayName("Authenticated link creation records the owner while guests stay anonymous")
    void authenticatedCreationRecordsOwner() throws Exception {
        MvcResult registration = register("owner@example.com");
        Number idClaim = JsonPath.read(
                registration.getResponse().getContentAsString(), "$.user.id");
        Long userId = idClaim.longValue();

        mockMvc.perform(post(LINKS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(registration))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/owned\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.destinationUrl").value("https://example.com/owned"));

        List<Link> owned = links.findByOwnerIdOrderByCreatedAtDesc(userId);
        assertThat(owned).hasSize(1);
        assertThat(owned.get(0).getOwnerId()).isEqualTo(userId);

        mockMvc.perform(post(LINKS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/guest\"}"))
                .andExpect(status().isCreated());

        assertThat(links.findByOwnerIdOrderByCreatedAtDesc(userId)).hasSize(1);
    }

    @Test
    @DisplayName("A disabled account cannot use an otherwise valid access token")
    void disabledAccountCannotReadProfile() throws Exception {
        MvcResult registration = register("disabled@example.com");
        String bearer = accessToken(registration);

        AppUser user = users.findByEmail("disabled@example.com").orElseThrow();
        user.setStatus(UserStatus.DISABLED);
        users.saveAndFlush(user);

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"));
    }

    @Test
    @DisplayName("PATCH /me updates the display name, clears it and requires authentication")
    void patchUpdatesDisplayName() throws Exception {
        MvcResult registration = register("profile-edit@example.com");
        String bearer = "Bearer " + accessToken(registration);

        mockMvc.perform(patch(ME)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"New Name\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.email").value("profile-edit@example.com"))
                .andExpect(jsonPath("$.displayName").value("New Name"));

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("New Name"));

        mockMvc.perform(patch(ME)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").doesNotExist());
        assertThat(users.findByEmail("profile-edit@example.com").orElseThrow().getDisplayName())
                .isNull();

        mockMvc.perform(patch(ME)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Changed\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Blank email leaves the address unchanged")
    void blankEmailLeavesAddressUnchanged() throws Exception {
        MvcResult registration = register("blank-email@example.com");
        String bearer = "Bearer " + accessToken(registration);

        mockMvc.perform(patch(ME)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"displayName\":\"Still Here\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("blank-email@example.com"))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist());

        assertThat(users.findByEmail("blank-email@example.com").orElseThrow().getEmail())
                .isEqualTo("blank-email@example.com");
    }

    @Test
    @DisplayName("Email change stays pending until its code is confirmed")
    void emailChangeRequiresVerification() throws Exception {
        MvcResult registration = register("change@example.com");
        String bearer = "Bearer " + accessToken(registration);
        AppUser user = users.findByEmail("change@example.com").orElseThrow();

        mockMvc.perform(patch(ME)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Changed@Example.Com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("change@example.com"))
                .andExpect(jsonPath("$.pendingEmail").value("changed@example.com"));

        assertThat(users.findByEmail("change@example.com").orElseThrow().getPendingEmail())
                .isEqualTo("changed@example.com");
        assertThat(users.findByEmail("changed@example.com")).isEmpty();
        String code = AuthTestFixtures.codeFor("changed@example.com");
        assertThat(code).matches("\\d{6}");

        mockMvc.perform(post("/api/v1/auth/verify-email/confirm-change")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + differentFrom(code) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid verification code"));

        mockMvc.perform(post("/api/v1/auth/verify-email/confirm-change")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("changed@example.com"))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist());

        AppUser updated = users.findById(user.getId()).orElseThrow();
        assertThat(updated.getEmail()).isEqualTo("changed@example.com");
        assertThat(updated.getPendingEmail()).isNull();

        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("changed@example.com", "correct-horse")))
                .andExpect(status().isOk());
        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("change@example.com", "correct-horse")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A pending address already in use is rejected with 409")
    void takenPendingEmailIsRejected() throws Exception {
        register("taken@example.com");
        MvcResult registration = register("claimant@example.com");
        String bearer = "Bearer " + accessToken(registration);

        mockMvc.perform(patch(ME)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"taken@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Email already registered"));

        assertThat(users.findByEmail("claimant@example.com").orElseThrow().getPendingEmail())
                .isNull();
    }

    @Test
    @DisplayName("Changing the password updates credentials and revokes other sessions only")
    void changePasswordRevokesOtherSessions() throws Exception {
        MvcResult first = register("password-change@example.com");
        MvcResult second = mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("password-change@example.com", "correct-horse")))
                .andExpect(status().isOk())
                .andReturn();

        String firstRefresh = refreshToken(first);
        String secondRefresh = refreshToken(second);
        String firstBearer = "Bearer " + accessToken(first);

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, firstBearer)
                        .cookie(new Cookie(REFRESH_COOKIE, firstRefresh))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(passwordJson("correct-horse", "new-correct-horse")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        AppUser user = users.findByEmail("password-change@example.com").orElseThrow();
        assertThat(passwordEncoder.matches("new-correct-horse", user.getPasswordHash())).isTrue();

        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("password-change@example.com", "correct-horse")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("password-change@example.com", "new-correct-horse")))
                .andExpect(status().isOk());

        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, firstRefresh)))
                .andExpect(status().isOk());
        mockMvc.perform(post(REFRESH).cookie(new Cookie(REFRESH_COOKIE, secondRefresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Password change rejects a wrong current password, a reused password and guests")
    void changePasswordValidatesInputAndAuth() throws Exception {
        MvcResult registration = register("password-guard@example.com");
        String bearer = "Bearer " + accessToken(registration);
        String refresh = refreshToken(registration);

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .cookie(new Cookie(REFRESH_COOKIE, refresh))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(passwordJson("wrong-password", "new-correct-horse")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Incorrect password"));

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .cookie(new Cookie(REFRESH_COOKIE, refresh))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(passwordJson("correct-horse", "correct-horse")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid password"));

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(passwordJson("correct-horse", "new-correct-horse")))
                .andExpect(status().isUnauthorized());

        assertThat(passwordEncoder.matches("correct-horse",
                users.findByEmail("password-guard@example.com").orElseThrow().getPasswordHash()))
                .isTrue();
    }

    @Test
    @DisplayName("Password reset is generic for unknown accounts and revokes every session")
    void passwordResetUsesMailedCode() throws Exception {
        MvcResult first = register("reset@example.com");
        MvcResult second = mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("reset@example.com", "correct-horse")))
                .andExpect(status().isOk())
                .andReturn();
        String firstRefresh = refreshToken(first);
        String secondRefresh = refreshToken(second);

        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"reset@example.com\"}"))
                .andExpect(status().isAccepted());
        String code = AuthTestFixtures.codeFor("reset@example.com");

        mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson("reset@example.com", differentFrom(code), "new-password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid verification code"));

        mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson("reset@example.com", code, "new-password")))
                .andExpect(status().isNoContent());

        AppUser user = users.findByEmail("reset@example.com").orElseThrow();
        assertThat(passwordEncoder.matches("new-password", user.getPasswordHash())).isTrue();
        assertThat(session(firstRefresh).getRevokedAt()).isNotNull();
        assertThat(session(secondRefresh).getRevokedAt()).isNotNull();

        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("reset@example.com", "correct-horse")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("reset@example.com", "new-password")))
                .andExpect(status().isOk());
    }

    private MvcResult register(String email) throws Exception {
        return AuthTestFixtures.registerAndVerify(mockMvc, email);
    }

    private MvcResult register(String email, String password, String displayName) throws Exception {
        return AuthTestFixtures.registerAndVerify(mockMvc, email, password, displayName);
    }

    private static String differentFrom(String code) {
        return code.equals("999999") ? "000000" : "999999";
    }

    private AuthSession session(String rawToken) {
        return sessions.findByRefreshTokenHash(TokenHasher.sha256Hex(rawToken)).orElseThrow();
    }

    private static String accessToken(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static String refreshToken(MvcResult result) throws Exception {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        String pair = setCookie.substring(0, setCookie.indexOf(';'));
        return pair.substring(pair.indexOf('=') + 1);
    }

    private static String registerJson(String email, String password, String displayName) {
        String name = displayName == null ? "" : ",\"displayName\":\"" + displayName + "\"";
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"" + name + "}";
    }

    private static String loginJson(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String verifyJson(String email, String code) {
        return "{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}";
    }

    private static String passwordJson(String currentPassword, String newPassword) {
        return "{\"currentPassword\":\"" + currentPassword + "\",\"newPassword\":\""
                + newPassword + "\"}";
    }

    private static String resetJson(String email, String code, String newPassword) {
        return "{\"email\":\"" + email + "\",\"code\":\"" + code
                + "\",\"newPassword\":\"" + newPassword + "\"}";
    }
}
