package com.streamsphere.backend.auth;

import com.streamsphere.backend.auth.domain.RefreshToken;
import com.streamsphere.backend.auth.domain.RevokedReason;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.auth.security.RefreshCookieService;
import com.streamsphere.backend.auth.security.RefreshTokenProperties;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.HttpCookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class RefreshTokenIntegrationTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:3000";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        cleanDatabase();
    }

    @AfterEach
    void cleanDatabase() {
        refreshTokenRepository.deleteAllInBatch();
        userRoleRepository.deleteAllInBatch();
        userCredentialRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void refreshRotatesTokenAIntoTokenBAndHashesInDatabase() throws Exception {
        SessionCookies session1 = registerAndLogin("rotate@example.com");
        String tokenA = session1.refreshToken();
        String hashA = sha256Hex(tokenA);

        RefreshToken storedA = refreshTokenRepository.findByTokenHash(hashA).orElseThrow();
        assertThat(storedA.getTokenHash()).isEqualTo(hashA);
        assertThat(storedA.getTokenHash()).isNotEqualTo(tokenA);
        assertThat(storedA.getParent()).isNull();

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session1.csrfToken())
                        .header("User-Agent", "StreamSphere-Desktop-Browser")
                        .cookie(session1.asCookies()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        SessionCookies session2 = extractSessionCookies(refreshResult);
        String tokenB = session2.refreshToken();
        assertThat(tokenB).isNotBlank().isNotEqualTo(tokenA);
        assertThat(session2.csrfToken()).isNotBlank().isNotEqualTo(session1.csrfToken());
        assertBothSessionCookiesSet(session2);

        RefreshToken updatedA = refreshTokenRepository.findByTokenHash(hashA).orElseThrow();
        RefreshToken storedB = refreshTokenRepository.findByTokenHash(sha256Hex(tokenB)).orElseThrow();

        assertThat(updatedA.getRevokedAt()).isNotNull();
        assertThat(updatedA.getRevokedReason()).isEqualTo(RevokedReason.ROTATED);

        assertThat(storedB.getRevokedAt()).isNull();
        assertThat(storedB.getFamilyId()).isEqualTo(storedA.getFamilyId());
        assertThat(storedB.getParent().getId()).isEqualTo(storedA.getId());
    }

    @Test
    void reusingTokenAFailsRevokesEntireFamilyPersistsAfter401AndBlocksTokenB() throws Exception {
        SessionCookies session1 = registerAndLogin("reuse@example.com");
        String tokenA = session1.refreshToken();

        // Legitimate rotation: A -> B
        MvcResult firstRefresh = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session1.csrfToken())
                        .cookie(session1.asCookies()))
                .andExpect(status().isOk())
                .andReturn();

        SessionCookies session2 = extractSessionCookies(firstRefresh);
        String tokenB = session2.refreshToken();
        UUID familyId = refreshTokenRepository.findByTokenHash(sha256Hex(tokenA)).orElseThrow().getFamilyId();

        // Attacker replays already-rotated Token A -> HTTP 401 + cleared cookie + family revoked
        MvcResult reuseResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session2.csrfToken())
                        .cookie(new Cookie("ss_refresh", tokenA), new Cookie("ss_csrf", session2.csrfToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andReturn();

        assertRefreshCookieCleared(reuseResult);

        // Verify revocation actually committed to PostgreSQL despite the 401 response
        RefreshToken reloadedB = refreshTokenRepository.findByTokenHash(sha256Hex(tokenB)).orElseThrow();
        assertThat(reloadedB.getRevokedAt()).isNotNull();
        assertThat(reloadedB.getRevokedReason()).isEqualTo(RevokedReason.REUSE_DETECTED);
        assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(familyId)).isZero();

        // Legitimate holder presenting Token B must now also fail
        MvcResult tokenBAttempt = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session2.csrfToken())
                        .cookie(session2.asCookies()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andReturn();

        assertRefreshCookieCleared(tokenBAttempt);
    }

    @Test
    void expiredAndUnknownAndMissingRefreshTokensAreRejectedAndCleared() throws Exception {
        SessionCookies session = registerAndLogin("expired@example.com");
        User user = userRepository.findByEmail("expired@example.com").orElseThrow();

        // Unknown token
        MvcResult unknownResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(new Cookie("ss_refresh", "nonexistent-random-token"), new Cookie("ss_csrf", session.csrfToken())))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertRefreshCookieCleared(unknownResult);

        // Missing refresh cookie
        MvcResult missingResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(new Cookie("ss_csrf", session.csrfToken())))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertRefreshCookieCleared(missingResult);

        // Expired token inserted directly into PostgreSQL
        String rawExpired = "expired-token-value-" + UUID.randomUUID();
        refreshTokenRepository.save(new RefreshToken(
                user,
                UUID.randomUUID(),
                null,
                sha256Hex(rawExpired),
                Instant.now().minus(5, ChronoUnit.MINUTES),
                null,
                null
        ));

        MvcResult expiredResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(new Cookie("ss_refresh", rawExpired), new Cookie("ss_csrf", session.csrfToken())))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertRefreshCookieCleared(expiredResult);
    }

    @Test
    void logoutRevokesOnlyCurrentDeviceFamilyAndIsIdempotent() throws Exception {
        SessionCookies device1 = registerAndLogin("multidevice@example.com");
        SessionCookies device2 = login("multidevice@example.com", "StrongPassword!123");

        UUID family1 = refreshTokenRepository.findByTokenHash(sha256Hex(device1.refreshToken())).orElseThrow().getFamilyId();
        UUID family2 = refreshTokenRepository.findByTokenHash(sha256Hex(device2.refreshToken())).orElseThrow().getFamilyId();
        assertThat(family1).isNotEqualTo(family2);

        // Logout device 1
        MvcResult logoutResult = mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", device1.csrfToken())
                        .cookie(device1.asCookies()))
                .andExpect(status().isNoContent())
                .andReturn();
        assertRefreshCookieCleared(logoutResult);

        // Repeated logout is safe and idempotent
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", device1.csrfToken())
                        .cookie(device1.asCookies()))
                .andExpect(status().isNoContent());

        RefreshToken revokedDevice1 = refreshTokenRepository.findByTokenHash(sha256Hex(device1.refreshToken())).orElseThrow();
        assertThat(revokedDevice1.getRevokedReason()).isEqualTo(RevokedReason.LOGOUT);
        assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(family1)).isZero();

        // Device 2's family remains active and can still refresh
        assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(family2)).isEqualTo(1L);
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", device2.csrfToken())
                        .cookie(device2.asCookies()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void logoutAllRequiresAuthenticationRevokesEveryFamilyForAuthenticatedUserAndIgnoresClientUserId() throws Exception {
        SessionCookies aliceSession1 = registerAndLogin("alice-logoutall@example.com");
        SessionCookies aliceSession2 = login("alice-logoutall@example.com", "StrongPassword!123");
        SessionCookies bobSession = registerAndLogin("bob-logoutall@example.com");

        UUID aliceId = userRepository.findByEmail("alice-logoutall@example.com").orElseThrow().getId();
        UUID bobId = userRepository.findByEmail("bob-logoutall@example.com").orElseThrow().getId();

        // Unauthenticated logout-all is rejected
        mockMvc.perform(post("/api/v1/auth/logout-all"))
                .andExpect(status().isUnauthorized());

        // Alice calls logout-all while passing Bob's userId in payload -> must only revoke Alice's tokens
        MvcResult logoutAllResult = mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceSession1.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + bobId + "\"}"))
                .andExpect(status().isNoContent())
                .andReturn();
        assertRefreshCookieCleared(logoutAllResult);

        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(aliceId)).isZero();
        assertThat(refreshTokenRepository.findByTokenHash(sha256Hex(aliceSession2.refreshToken())).orElseThrow()
                .getRevokedReason()).isEqualTo(RevokedReason.LOGOUT_ALL);

        // Bob's session is completely untouched
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(bobId)).isEqualTo(1L);
    }

    @Test
    void suspendedUsersCannotRefreshAndActiveSessionsAreRevoked() throws Exception {
        SessionCookies session = registerAndLogin("suspended@example.com");
        User user = userRepository.findByEmail("suspended@example.com").orElseThrow();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.saveAndFlush(user);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(session.asCookies()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
                .andReturn();

        assertRefreshCookieCleared(result);
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(user.getId())).isZero();
    }

    @Test
    void concurrentRefreshRequestsAllowAtMostOneSuccessAndEnforceStrictReuseDetection() throws Exception {
        SessionCookies session = registerAndLogin("race@example.com");
        UUID familyId = refreshTokenRepository.findByTokenHash(sha256Hex(session.refreshToken()))
                .orElseThrow()
                .getFamilyId();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<MvcResult> req1 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/auth/refresh")
                                .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                                .header("X-CSRF-TOKEN", session.csrfToken())
                                .cookie(session.asCookies()))
                        .andReturn();
            });
            Future<MvcResult> req2 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/auth/refresh")
                                .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                                .header("X-CSRF-TOKEN", session.csrfToken())
                                .cookie(session.asCookies()))
                        .andReturn();
            });

            ready.await();
            start.countDown();

            MvcResult r1 = req1.get();
            MvcResult r2 = req2.get();
            List<Integer> statuses = List.of(r1.getResponse().getStatus(), r2.getResponse().getStatus());

            assertThat(statuses).containsExactlyInAnyOrder(200, 401);
            // Under strict reuse policy, the second serialized request sees the already-rotated row
            // and revokes the whole family (including the newly issued child token).
            assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(familyId)).isZero();

            MvcResult winnerResult = r1.getResponse().getStatus() == 200 ? r1 : r2;
            SessionCookies winnerSession = extractSessionCookies(winnerResult);
            mockMvc.perform(post("/api/v1/auth/refresh")
                            .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                            .header("X-CSRF-TOKEN", winnerSession.csrfToken())
                            .cookie(winnerSession.asCookies()))
                    .andExpect(status().isUnauthorized());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void cookieAttributesMatchSpecificationForTestAndProdConfigurations() throws Exception {
        SessionCookies registerSession = registerAndLogin("cookies@example.com");
        assertBothSessionCookiesSet(registerSession);

        SessionCookies loginSession = login("cookies@example.com", "StrongPassword!123");
        assertBothSessionCookiesSet(loginSession);

        // Verify GET /api/v1/auth/csrf issues matching ss_csrf cookie + body token
        MvcResult csrfResult = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.csrfToken").isNotEmpty())
                .andReturn();
        String csrfBodyToken = jsonMapper.readTree(csrfResult.getResponse().getContentAsString())
                .get("csrfToken").asString();
        assertThat(csrfResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(header -> {
            assertThat(header).startsWith("ss_csrf=" + csrfBodyToken);
            assertThat(header).doesNotContain("HttpOnly");
            assertThat(header).contains("SameSite=Lax");
            assertThat(header).contains("Path=/");
            assertThat(header).contains("Max-Age=1209600");
        });

        // Verify production RefreshTokenProperties fails closed with cookieSecure=true and __Host-ss_csrf
        RefreshTokenProperties prodDefaults = new RefreshTokenProperties(
                null, null, null, null, null, null, null, null
        );
        assertThat(prodDefaults.cookieSecure()).isTrue();
        assertThat(prodDefaults.csrfCookieName()).isEqualTo("__Host-ss_csrf");
        assertThat(prodDefaults.requireOriginValidation()).isTrue();

        assertThatThrownBy(() -> new RefreshTokenProperties(
                null, null, false, null, null, "__Host-ss_csrf", null, null
        )).isInstanceOf(IllegalStateException.class);

        RefreshCookieService prodCookieService = new RefreshCookieService(prodDefaults);
        MockHttpServletResponse prodResponse = new MockHttpServletResponse();
        prodCookieService.addRefreshCookie(prodResponse, "opaque-token");
        prodCookieService.issueCsrfCookie(prodResponse);
        List<String> prodHeaders = prodResponse.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(prodHeaders).hasSize(2);
        assertThat(prodHeaders.get(0))
                .startsWith("ss_refresh=")
                .contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/auth", "Max-Age=1209600")
                .doesNotContain("Domain=");
        assertThat(prodHeaders.get(1))
                .startsWith("__Host-ss_csrf=")
                .contains("Secure", "SameSite=Lax", "Path=/", "Max-Age=1209600")
                .doesNotContain("HttpOnly", "Domain=");
    }

    @Test
    void loginAndRegistrationEnforceExplicitOriginAndCrossSiteChecks() throws Exception {
        String registerPayload = """
                {
                  "email": "origintest@example.com",
                  "password": "StrongPassword!123",
                  "displayName": "Origin User"
                }
                """;

        // Cross-origin registration rejected
        mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));
        assertThat(userRepository.existsByEmail("origintest@example.com")).isFalse();

        // Missing Origin on registration rejected
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));
        assertThat(userRepository.existsByEmail("origintest@example.com")).isFalse();

        // Sec-Fetch-Site: cross-site on registration rejected even with allowed Origin spoofed
        mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("Sec-Fetch-Site", "cross-site")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"));
        assertThat(userRepository.existsByEmail("origintest@example.com")).isFalse();

        // Valid same-origin registration succeeds and issues both cookies
        SessionCookies regSession = registerAndLogin("origintest@example.com");
        assertBothSessionCookiesSet(regSession);
        assertThat(userRepository.existsByEmail("origintest@example.com")).isTrue();
        UUID userId = userRepository.findByEmail("origintest@example.com").orElseThrow().getId();

        String loginPayload = """
                {
                  "email": "origintest@example.com",
                  "password": "StrongPassword!123"
                }
                """;

        // Cross-origin login rejected and does not emit cookies or create refresh session
        MvcResult crossOriginLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"))
                .andReturn();
        assertThat(crossOriginLogin.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(userId)).isEqualTo(1L);

        // Missing Origin on login rejected and does not emit cookies or create refresh session
        MvcResult missingOriginLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"))
                .andReturn();
        assertThat(missingOriginLogin.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(userId)).isEqualTo(1L);

        // Valid same-origin login succeeds, emits both cookies, and creates new session family
        SessionCookies loginSession = login("origintest@example.com", "StrongPassword!123");
        assertBothSessionCookiesSet(loginSession);
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(userId)).isEqualTo(2L);
    }

    @Test
    void cookieEndpointsRejectDisallowedOriginCrossSiteFetchAndMissingCsrfWithoutClearingCookie() throws Exception {
        SessionCookies session = registerAndLogin("csrf@example.com");
        UUID familyId = refreshTokenRepository.findByTokenHash(sha256Hex(session.refreshToken()))
                .orElseThrow()
                .getFamilyId();

        // Cross-origin request with otherwise valid cookies/header -> 403
        MvcResult badOrigin = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(session.asCookies()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"))
                .andReturn();
        assertThat(badOrigin.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();

        // Missing Origin/Referer -> 403
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(session.asCookies()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));

        // Sec-Fetch-Site: cross-site -> 403
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("Sec-Fetch-Site", "cross-site")
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(session.asCookies()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"));

        // Missing or mismatched CSRF header -> 403
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", "wrong-csrf-token")
                        .cookie(session.asCookies()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"));

        // Forged attempts must not have revoked or cleared the legitimate session
        assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(familyId)).isEqualTo(1L);
    }

    @Test
    void rejectsAmbiguousDuplicateCsrfOrRefreshCookies() throws Exception {
        SessionCookies session = registerAndLogin("duplicate-cookies@example.com");
        UUID familyId = refreshTokenRepository.findByTokenHash(sha256Hex(session.refreshToken()))
                .orElseThrow()
                .getFamilyId();

        // Duplicate ss_csrf cookies (e.g., host-only + injected parent-domain cookie) must be rejected 403
        // even when X-CSRF-TOKEN matches the first cookie.
        MvcResult duplicateCsrf = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(
                                new Cookie("ss_refresh", session.refreshToken()),
                                new Cookie("ss_csrf", session.csrfToken()),
                                new Cookie("ss_csrf", "injected-parent-domain-value")
                        ))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"))
                .andReturn();
        assertThat(duplicateCsrf.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();

        // Same rejection applies on /logout
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(
                                new Cookie("ss_refresh", session.refreshToken()),
                                new Cookie("ss_csrf", session.csrfToken()),
                                new Cookie("ss_csrf", "injected-parent-domain-value")
                        ))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"));

        // Duplicate ss_refresh cookies must also be rejected rather than picking one arbitrarily
        MvcResult duplicateRefresh = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", session.csrfToken())
                        .cookie(
                                new Cookie("ss_refresh", session.refreshToken()),
                                new Cookie("ss_refresh", "second-injected-refresh-token"),
                                new Cookie("ss_csrf", session.csrfToken())
                        ))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andReturn();
        assertRefreshCookieCleared(duplicateRefresh);

        // Session remained intact (not rotated under ambiguous duplicate-cookie attempts)
        assertThat(refreshTokenRepository.countByFamilyIdAndRevokedAtIsNull(familyId)).isEqualTo(1L);
    }

    private SessionCookies registerAndLogin(String email) throws Exception {
        String payload = """
                {
                  "email": "%s",
                  "password": "StrongPassword!123",
                  "displayName": "Test User"
                }
                """.formatted(email);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return extractSessionCookies(result);
    }

    private SessionCookies login(String email, String password) throws Exception {
        String payload = """
                {
                  "email": "%s",
                  "password": "%s"
                }
                """.formatted(email, password);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn();
        return extractSessionCookies(result);
    }

    private SessionCookies extractSessionCookies(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        JsonNode json = jsonMapper.readTree(body);
        String accessToken = json.hasNonNull("accessToken") ? json.get("accessToken").asString() : null;

        List<String> setCookieHeaders = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String refreshToken = null;
        String csrfToken = null;
        for (String header : setCookieHeaders) {
            for (HttpCookie parsed : HttpCookie.parse(header)) {
                if ("ss_refresh".equals(parsed.getName())) {
                    refreshToken = parsed.getValue();
                } else if ("ss_csrf".equals(parsed.getName())) {
                    csrfToken = parsed.getValue();
                }
            }
        }
        return new SessionCookies(accessToken, refreshToken, csrfToken, setCookieHeaders);
    }

    private void assertBothSessionCookiesSet(SessionCookies session) {
        assertThat(session.setCookieHeaders()).anySatisfy(header -> {
            assertThat(header).startsWith("ss_refresh=");
            assertThat(header).contains("HttpOnly");
            assertThat(header).contains("SameSite=Lax");
            assertThat(header).contains("Path=/api/v1/auth");
            assertThat(header).contains("Max-Age=1209600");
        });
        assertThat(session.setCookieHeaders()).anySatisfy(header -> {
            assertThat(header).startsWith("ss_csrf=");
            assertThat(header).doesNotContain("HttpOnly");
            assertThat(header).contains("SameSite=Lax");
            assertThat(header).contains("Path=/");
            assertThat(header).contains("Max-Age=1209600");
        });
    }

    private void assertRefreshCookieCleared(MvcResult result) {
        List<String> headers = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(headers).anySatisfy(header -> {
            assertThat(header).startsWith("ss_refresh=;");
            assertThat(header).contains("Max-Age=0");
            assertThat(header).contains("Path=/api/v1/auth");
            assertThat(header).contains("HttpOnly");
            assertThat(header).contains("SameSite=Lax");
        });
        assertThat(headers).anySatisfy(header -> {
            assertThat(header).startsWith("ss_csrf=;");
            assertThat(header).contains("Max-Age=0");
            assertThat(header).contains("Path=/");
            assertThat(header).doesNotContain("HttpOnly");
            assertThat(header).contains("SameSite=Lax");
        });
    }

    private static String sha256Hex(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hashed);
    }

    private record SessionCookies(
            String accessToken,
            String refreshToken,
            String csrfToken,
            List<String> setCookieHeaders
    ) {
        Cookie[] asCookies() {
            return new Cookie[]{
                    new Cookie("ss_refresh", refreshToken),
                    new Cookie("ss_csrf", csrfToken)
            };
        }
    }
}
