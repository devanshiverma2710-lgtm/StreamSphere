package com.streamsphere.backend.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.streamsphere.backend.auth.domain.AuthProvider;
import com.streamsphere.backend.auth.domain.ExternalIdentity;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.application.RoleAssignmentService;
import com.streamsphere.backend.auth.infrastructure.ExternalIdentityRepository;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class GoogleOAuthIntegrationTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:3000";
    private static final String TEST_CLIENT_ID = "test-google-client-id";
    private static final String TEST_CLIENT_SECRET = "test-google-client-secret";
    private static final String TRUSTED_KID = "google-test-key-1";

    private static HttpServer mockGoogleServer;
    private static int mockServerPort;
    private static KeyPair trustedGoogleKeyPair;
    private static KeyPair untrustedKeyPair;
    private static volatile MockTokenScenario currentScenario;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private ExternalIdentityRepository externalIdentityRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RoleAssignmentService roleAssignmentService;

    @Autowired
    private JwtDecoder streamSphereJwtDecoder;

    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mockMvc;

    @BeforeAll
    static void startMockGoogleOidcServer() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        trustedGoogleKeyPair = kpg.generateKeyPair();
        untrustedKeyPair = kpg.generateKeyPair();

        mockGoogleServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockServerPort = mockGoogleServer.getAddress().getPort();

        mockGoogleServer.createContext("/jwks", exchange -> {
            RSAKey rsaJwk = new RSAKey.Builder((RSAPublicKey) trustedGoogleKeyPair.getPublic())
                    .keyID(TRUSTED_KID)
                    .build();
            String jwksJson = new JWKSet(rsaJwk).toString();
            sendJson(exchange, 200, jwksJson);
        });

        mockGoogleServer.createContext("/token", exchange -> {
            String formBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> params = parseFormBody(formBody);

            MockTokenScenario scenario = currentScenario;
            if (scenario == null) {
                sendJson(exchange, 400, "{\"error\":\"invalid_request\"}");
                return;
            }

            // Enforce PKCE S256 verification on the mock token endpoint
            String codeVerifier = params.get("code_verifier");
            if (scenario.expectedCodeChallenge() != null) {
                if (codeVerifier == null || !sha256Base64Url(codeVerifier).equals(scenario.expectedCodeChallenge())) {
                    sendJson(exchange, 400, "{\"error\":\"invalid_grant\",\"error_description\":\"PKCE verification failed\"}");
                    return;
                }
            }

            try {
                String idToken = signGoogleIdToken(scenario);
                String tokenJson = """
                        {
                          "access_token": "google-access-token-not-for-api",
                          "token_type": "Bearer",
                          "expires_in": 3600,
                          "id_token": "%s"
                        }
                        """.formatted(idToken);
                sendJson(exchange, 200, tokenJson);
            } catch (Exception ex) {
                sendJson(exchange, 500, "{\"error\":\"server_error\"}");
            }
        });

        mockGoogleServer.createContext("/userinfo", exchange -> {
            MockTokenScenario scenario = currentScenario;
            String userInfoJson = """
                    {
                      "sub": "%s",
                      "email": "%s",
                      "email_verified": %s,
                      "name": "%s"
                    }
                    """.formatted(
                    scenario.sub(),
                    scenario.email(),
                    scenario.emailVerified(),
                    scenario.name()
            );
            sendJson(exchange, 200, userInfoJson);
        });

        mockGoogleServer.start();
    }

    @AfterAll
    static void stopMockGoogleOidcServer() {
        if (mockGoogleServer != null) {
            mockGoogleServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerMockGoogleOAuthProperties(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + mockServerPort;
        registry.add("streamsphere.security.oauth2.google.client-id", () -> TEST_CLIENT_ID);
        registry.add("streamsphere.security.oauth2.google.client-secret", () -> TEST_CLIENT_SECRET);
        registry.add("streamsphere.security.oauth2.google.authorization-uri", () -> baseUrl + "/authorize");
        registry.add("streamsphere.security.oauth2.google.token-uri", () -> baseUrl + "/token");
        registry.add("streamsphere.security.oauth2.google.user-info-uri", () -> baseUrl + "/userinfo");
        registry.add("streamsphere.security.oauth2.google.jwk-set-uri", () -> baseUrl + "/jwks");
        registry.add("streamsphere.security.oauth2.google.issuer-uri", () -> baseUrl);
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        cleanDatabase();
    }

    @AfterEach
    void cleanDatabase() {
        currentScenario = null;
        refreshTokenRepository.deleteAllInBatch();
        externalIdentityRepository.deleteAllInBatch();
        userRoleRepository.deleteAllInBatch();
        userCredentialRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void newGoogleRegistrationCreatesUserExternalIdentityViewerRoleNoCredentialAndIssuesTokens() throws Exception {
        AuthorizationStart authStart = startGoogleLogin();
        assertThat(authStart.codeChallenge()).isNotBlank();
        assertThat(authStart.codeChallengeMethod()).isEqualTo("S256");
        assertThat(authStart.nonce()).isNotBlank();
        assertThat(authStart.state()).isNotBlank();

        currentScenario = MockTokenScenario.valid(
                "google-sub-new-001",
                "NewGoogleUser@Example.COM",
                true,
                "Google Newbie",
                authStart.nonce(),
                authStart.codeChallenge()
        );

        MvcResult callbackResult = executeCallback(authStart.stateCookie(), "auth-code-1", authStart.state());
        assertThat(callbackResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(callbackResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?status=success");
        assertStateCookieCleared(callbackResult);

        // User created with normalized email, ExternalIdentity persisted, VIEWER assigned, NO UserCredential
        User createdUser = userRepository.findByEmail("newgoogleuser@example.com").orElseThrow();
        assertThat(createdUser.getDisplayName()).isEqualTo("Google Newbie");
        assertThat(userCredentialRepository.findById(createdUser.getId())).isEmpty();

        ExternalIdentity identity = externalIdentityRepository
                .findByProviderAndProviderSubject(AuthProvider.GOOGLE, "google-sub-new-001")
                .orElseThrow();
        assertThat(identity.getUser().getId()).isEqualTo(createdUser.getId());
        assertThat(identity.isEmailVerified()).isTrue();
        assertThat(roleAssignmentService.findRoleNamesForUser(createdUser.getId()))
                .containsExactly(RoleName.VIEWER);

        // Refresh + CSRF cookies issued; calling /refresh mints StreamSphere RS256 access JWT
        Cookie refreshCookie = extractCookie(callbackResult, "ss_refresh");
        Cookie csrfCookie = extractCookie(callbackResult, "ss_csrf");
        assertThat(refreshCookie).isNotNull();
        assertThat(csrfCookie).isNotNull();

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header("X-CSRF-TOKEN", csrfCookie.getValue())
                        .cookie(refreshCookie, csrfCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(createdUser.getId().toString()))
                .andExpect(jsonPath("$.user.roles[0]").value("VIEWER"))
                .andReturn();

        String streamSphereAccessToken = jsonMapper.readTree(refreshResult.getResponse().getContentAsString())
                .get("accessToken").asString();
        Jwt decoded = streamSphereJwtDecoder.decode(streamSphereAccessToken);
        assertThat(decoded.getSubject()).isEqualTo(createdUser.getId().toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("streamsphere-api");
        assertThat(decoded.getAudience()).containsExactly("streamsphere-web");
    }

    @Test
    void existingGoogleIdentityLogsInByProviderSubjectEvenIfEmailChanged() throws Exception {
        User user = new User("original@streamsphere.tv", "Original Name");
        user = userRepository.saveAndFlush(user);
        roleAssignmentService.assignDefaultViewerRole(user);
        externalIdentityRepository.saveAndFlush(
                new ExternalIdentity(user, AuthProvider.GOOGLE, "google-sub-existing", "original@streamsphere.tv", true)
        );

        AuthorizationStart authStart = startGoogleLogin();
        // Google ID token carries a new email, but immutable sub identifies the same account
        currentScenario = MockTokenScenario.valid(
                "google-sub-existing",
                "renamed-on-google@example.com",
                true,
                "Renamed Name",
                authStart.nonce(),
                authStart.codeChallenge()
        );

        MvcResult callbackResult = executeCallback(authStart.stateCookie(), "auth-code-2", authStart.state());
        assertThat(callbackResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(callbackResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?status=success");

        assertThat(userRepository.count()).isEqualTo(1L);
        assertThat(userRepository.findByEmail("renamed-on-google@example.com")).isEmpty();
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(user.getId())).isEqualTo(1L);
        assertThat(extractCookie(callbackResult, "ss_refresh")).isNotNull();
    }

    @Test
    void existingLocalEmailAccountDoesNotAutoLinkAndCreatesNoDuplicates() throws Exception {
        String localAccessToken = registerLocalUser("existing-local@example.com", "StrongPassword!123");
        assertThat(localAccessToken).isNotBlank();
        User localUser = userRepository.findByEmail("existing-local@example.com").orElseThrow();

        AuthorizationStart authStart = startGoogleLogin();
        currentScenario = MockTokenScenario.valid(
                "google-sub-collision",
                "EXISTING-LOCAL@example.com",
                true,
                "Attacker Google",
                authStart.nonce(),
                authStart.codeChallenge()
        );

        MvcResult callbackResult = executeCallback(authStart.stateCookie(), "auth-code-3", authStart.state());
        assertThat(callbackResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(callbackResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=account_exists");

        assertThat(userRepository.count()).isEqualTo(1L);
        assertThat(externalIdentityRepository.count()).isZero();
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(localUser.getId())).isEqualTo(1L);
        assertThat(extractCookie(callbackResult, "ss_refresh")).isNull();
    }

    @Test
    void explicitAuthenticatedLinkingBindsToJwtUserIgnoresClientUserIdAndBlocksReplay() throws Exception {
        // Unauthenticated link initiation must return 401 JSON (never 302 HTML login redirect)
        mockMvc.perform(post("/api/v1/auth/oauth/google/link"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String aliceToken = registerLocalUser("alice-link@example.com", "StrongPassword!123");
        registerLocalUser("bob-victim@example.com", "StrongPassword!123");
        User alice = userRepository.findByEmail("alice-link@example.com").orElseThrow();
        User bob = userRepository.findByEmail("bob-victim@example.com").orElseThrow();

        // Client attempts to spoof Bob's userId in the body; server must bind strictly to Alice's JWT sub
        MvcResult linkInit = mockMvc.perform(post("/api/v1/auth/oauth/google/link")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + bob.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorizationUrl").isNotEmpty())
                .andReturn();

        String authUrl = jsonMapper.readTree(linkInit.getResponse().getContentAsString())
                .get("authorizationUrl").asString();
        AuthorizationStart linkStart = parseAuthorizationStart(authUrl, extractCookie(linkInit, "ss_oauth_state"));

        currentScenario = MockTokenScenario.valid(
                "google-sub-alice-linked",
                "alice-personal-gmail@gmail.com",
                true,
                "Alice Linked",
                linkStart.nonce(),
                linkStart.codeChallenge()
        );

        MvcResult callbackResult = executeCallback(linkStart.stateCookie(), "auth-code-link", linkStart.state());
        assertThat(callbackResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(callbackResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/profile?status=linked");

        ExternalIdentity linked = externalIdentityRepository
                .findByProviderAndProviderSubject(AuthProvider.GOOGLE, "google-sub-alice-linked")
                .orElseThrow();
        assertThat(linked.getUser().getId()).isEqualTo(alice.getId());
        assertThat(externalIdentityRepository.existsByUserIdAndProvider(bob.getId(), AuthProvider.GOOGLE)).isFalse();

        // Replaying the exact same state + cookie must be rejected
        MvcResult replayResult = executeCallback(linkStart.stateCookie(), "auth-code-link", linkStart.state());
        assertThat(replayResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(replayResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_state");
    }

    @Test
    void rejectsLinkingGoogleSubjectAlreadyLinkedToAnotherAccount() throws Exception {
        User alice = new User("alice-owner@example.com", "Alice");
        alice = userRepository.saveAndFlush(alice);
        roleAssignmentService.assignDefaultViewerRole(alice);
        externalIdentityRepository.saveAndFlush(
                new ExternalIdentity(alice, AuthProvider.GOOGLE, "google-sub-shared", "alice@gmail.com", true)
        );

        String bobToken = registerLocalUser("bob-challenger@example.com", "StrongPassword!123");
        User bob = userRepository.findByEmail("bob-challenger@example.com").orElseThrow();

        MvcResult linkInit = mockMvc.perform(post("/api/v1/auth/oauth/google/link")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn();
        String authUrl = jsonMapper.readTree(linkInit.getResponse().getContentAsString())
                .get("authorizationUrl").asString();
        AuthorizationStart linkStart = parseAuthorizationStart(authUrl, extractCookie(linkInit, "ss_oauth_state"));

        currentScenario = MockTokenScenario.valid(
                "google-sub-shared",
                "alice@gmail.com",
                true,
                "Alice Shared",
                linkStart.nonce(),
                linkStart.codeChallenge()
        );

        MvcResult callbackResult = executeCallback(linkStart.stateCookie(), "auth-code-shared", linkStart.state());
        assertThat(callbackResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(callbackResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=identity_already_linked");

        assertThat(externalIdentityRepository.existsByUserIdAndProvider(bob.getId(), AuthProvider.GOOGLE)).isFalse();
        assertThat(externalIdentityRepository.findByProviderAndProviderSubject(AuthProvider.GOOGLE, "google-sub-shared")
                .orElseThrow().getUser().getId()).isEqualTo(alice.getId());
    }

    @Test
    void rejectsInvalidStateTamperedCookieAndMismatchedNonce() throws Exception {
        AuthorizationStart authStart = startGoogleLogin();

        // 1. State mismatch
        MvcResult wrongState = executeCallback(authStart.stateCookie(), "code-1", "forged-state");
        assertThat(wrongState.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_state");
        assertStateCookieCleared(wrongState);

        // 2. Tampered encrypted state cookie
        Cookie tamperedCookie = new Cookie("ss_oauth_state", authStart.stateCookie().getValue() + "tamper");
        MvcResult tampered = executeCallback(tamperedCookie, "code-1", authStart.state());
        assertThat(tampered.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_state");

        // 3. Valid state & PKCE, but mismatched nonce in Google ID token
        AuthorizationStart freshStart = startGoogleLogin();
        currentScenario = MockTokenScenario.valid(
                "google-sub-nonce",
                "nonce-fail@example.com",
                true,
                "Nonce User",
                "wrong-nonce-value",
                freshStart.codeChallenge()
        );

        MvcResult badNonce = executeCallback(freshStart.stateCookie(), "code-nonce", freshStart.state());
        assertThat(badNonce.getResponse().getStatus()).isEqualTo(302);
        assertThat(badNonce.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_nonce");

        assertThat(userRepository.count()).isZero();
        assertThat(externalIdentityRepository.count()).isZero();
    }

    @Test
    void rejectsInvalidIssuerAudienceSignatureAndExpiredIdTokenWithNoPartialRecords() throws Exception {
        String validIssuer = "http://127.0.0.1:" + mockServerPort;

        // 1. Wrong issuer
        AuthorizationStart s1 = startGoogleLogin();
        currentScenario = new MockTokenScenario(
                "sub-iss", "iss@example.com", true, "Iss", s1.nonce(), s1.codeChallenge(),
                "https://evil-issuer.example", TEST_CLIENT_ID, Instant.now().plus(10, ChronoUnit.MINUTES),
                (RSAPrivateKey) trustedGoogleKeyPair.getPrivate(), TRUSTED_KID
        );
        assertThat(executeCallback(s1.stateCookie(), "c1", s1.state()).getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_id_token");

        // 2. Wrong audience
        AuthorizationStart s2 = startGoogleLogin();
        currentScenario = new MockTokenScenario(
                "sub-aud", "aud@example.com", true, "Aud", s2.nonce(), s2.codeChallenge(),
                validIssuer, "another-client-id", Instant.now().plus(10, ChronoUnit.MINUTES),
                (RSAPrivateKey) trustedGoogleKeyPair.getPrivate(), TRUSTED_KID
        );
        assertThat(executeCallback(s2.stateCookie(), "c2", s2.state()).getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_id_token");

        // 3. Untrusted signature key
        AuthorizationStart s3 = startGoogleLogin();
        currentScenario = new MockTokenScenario(
                "sub-sig", "sig@example.com", true, "Sig", s3.nonce(), s3.codeChallenge(),
                validIssuer, TEST_CLIENT_ID, Instant.now().plus(10, ChronoUnit.MINUTES),
                (RSAPrivateKey) untrustedKeyPair.getPrivate(), TRUSTED_KID
        );
        assertThat(executeCallback(s3.stateCookie(), "c3", s3.state()).getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_id_token");

        // 4. Expired ID token
        AuthorizationStart s4 = startGoogleLogin();
        currentScenario = new MockTokenScenario(
                "sub-exp", "exp@example.com", true, "Exp", s4.nonce(), s4.codeChallenge(),
                validIssuer, TEST_CLIENT_ID, Instant.now().minus(5, ChronoUnit.MINUTES),
                (RSAPrivateKey) trustedGoogleKeyPair.getPrivate(), TRUSTED_KID
        );
        assertThat(executeCallback(s4.stateCookie(), "c4", s4.state()).getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=invalid_id_token");

        assertThat(userRepository.count()).isZero();
        assertThat(externalIdentityRepository.count()).isZero();
        assertThat(refreshTokenRepository.count()).isZero();
    }

    @Test
    void rejectsUnverifiedGoogleEmailWithNoDatabaseRecords() throws Exception {
        AuthorizationStart authStart = startGoogleLogin();
        currentScenario = MockTokenScenario.valid(
                "google-sub-unverified",
                "unverified@example.com",
                false,
                "Unverified User",
                authStart.nonce(),
                authStart.codeChallenge()
        );

        MvcResult result = executeCallback(authStart.stateCookie(), "code-unverified", authStart.state());
        assertThat(result.getResponse().getStatus()).isEqualTo(302);
        assertThat(result.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=email_not_verified");

        assertThat(userRepository.count()).isZero();
        assertThat(externalIdentityRepository.count()).isZero();
        assertThat(extractCookie(result, "ss_refresh")).isNull();
    }

    @Test
    void rejectsSuspendedUserOnGoogleLoginAndLink() throws Exception {
        User suspended = new User("suspended-google@example.com", "Suspended");
        suspended.setStatus(UserStatus.SUSPENDED);
        suspended = userRepository.saveAndFlush(suspended);
        roleAssignmentService.assignDefaultViewerRole(suspended);
        externalIdentityRepository.saveAndFlush(
                new ExternalIdentity(suspended, AuthProvider.GOOGLE, "google-sub-suspended", "suspended-google@example.com", true)
        );

        AuthorizationStart authStart = startGoogleLogin();
        currentScenario = MockTokenScenario.valid(
                "google-sub-suspended",
                "suspended-google@example.com",
                true,
                "Suspended",
                authStart.nonce(),
                authStart.codeChallenge()
        );

        MvcResult loginResult = executeCallback(authStart.stateCookie(), "code-suspended", authStart.state());
        assertThat(loginResult.getResponse().getStatus()).isEqualTo(302);
        assertThat(loginResult.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=account_disabled");
        assertThat(extractCookie(loginResult, "ss_refresh")).isNull();
        assertThat(refreshTokenRepository.countByUserIdAndRevokedAtIsNull(suspended.getId())).isZero();

        // Suspended user cannot initiate linking even with an existing access token
        String activeToken = registerLocalUser("to-suspend-link@example.com", "StrongPassword!123");
        User toSuspend = userRepository.findByEmail("to-suspend-link@example.com").orElseThrow();
        toSuspend.setStatus(UserStatus.SUSPENDED);
        userRepository.saveAndFlush(toSuspend);

        mockMvc.perform(post("/api/v1/auth/oauth/google/link")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + activeToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void handlesOAuthCancellationGracefullyWithZeroDatabaseRecords() throws Exception {
        AuthorizationStart authStart = startGoogleLogin();

        MvcResult cancelled = mockMvc.perform(get("/api/v1/auth/oauth2/callback/google")
                        .queryParam("error", "access_denied")
                        .queryParam("state", authStart.state())
                        .cookie(authStart.stateCookie()))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(cancelled.getResponse().getRedirectedUrl())
                .isEqualTo("http://localhost:3000/auth/oauth/callback?error=oauth_cancelled");
        assertStateCookieCleared(cancelled);
        assertThat(userRepository.count()).isZero();
        assertThat(externalIdentityRepository.count()).isZero();
        assertThat(refreshTokenRepository.count()).isZero();
    }

    private AuthorizationStart startGoogleLogin() throws Exception {
        MvcResult init = mockMvc.perform(get("/api/v1/auth/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        Cookie stateCookie = extractCookie(init, "ss_oauth_state");
        assertThat(stateCookie).isNotNull();
        return parseAuthorizationStart(init.getResponse().getRedirectedUrl(), stateCookie);
    }

    private MvcResult executeCallback(Cookie stateCookie, String code, String state) throws Exception {
        return mockMvc.perform(get("/api/v1/auth/oauth2/callback/google")
                        .queryParam("code", code)
                        .queryParam("state", state)
                        .cookie(stateCookie))
                .andReturn();
    }

    private String registerLocalUser(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s",
                                  "displayName": "Local User"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asString();
    }

    private AuthorizationStart parseAuthorizationStart(String redirectUrl, Cookie stateCookie) {
        var params = UriComponentsBuilder.fromUriString(redirectUrl).build().getQueryParams();
        return new AuthorizationStart(
                decodeParam(params.getFirst("state")),
                decodeParam(params.getFirst("nonce")),
                decodeParam(params.getFirst("code_challenge")),
                decodeParam(params.getFirst("code_challenge_method")),
                stateCookie
        );
    }

    private static String decodeParam(String value) {
        return value == null ? null : URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static Cookie extractCookie(MvcResult result, String name) {
        for (String header : result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)) {
            for (HttpCookie parsed : HttpCookie.parse(header)) {
                if (name.equals(parsed.getName()) && !parsed.getValue().isEmpty()) {
                    return new Cookie(parsed.getName(), parsed.getValue());
                }
            }
        }
        return null;
    }

    private static void assertStateCookieCleared(MvcResult result) {
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(header -> {
            assertThat(header).startsWith("ss_oauth_state=;");
            assertThat(header).contains("Max-Age=0");
            assertThat(header).contains("Path=/");
            assertThat(header).contains("HttpOnly");
        });
    }

    private static String signGoogleIdToken(MockTokenScenario scenario) throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(scenario.kid())
                .build();
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(scenario.issuer())
                .subject(scenario.sub())
                .audience(scenario.audience())
                .issueTime(Date.from(now.minusSeconds(10)))
                .expirationTime(Date.from(scenario.expiresAt()))
                .claim("nonce", scenario.nonce())
                .claim("email", scenario.email())
                .claim("email_verified", scenario.emailVerified())
                .claim("name", scenario.name())
                .build();

        SignedJWT signedJwt = new SignedJWT(header, claims);
        signedJwt.sign(new RSASSASigner(scenario.signingKey()));
        return signedJwt.serialize();
    }

    private static String sha256Base64Url(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashed);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Map<String, String> parseFormBody(String formBody) {
        Map<String, String> map = new HashMap<>();
        if (formBody == null || formBody.isBlank()) {
            return map;
        }
        for (String pair : formBody.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String val = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            map.put(key, val);
        }
        return map;
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private record AuthorizationStart(
            String state,
            String nonce,
            String codeChallenge,
            String codeChallengeMethod,
            Cookie stateCookie
    ) {
    }

    private record MockTokenScenario(
            String sub,
            String email,
            boolean emailVerified,
            String name,
            String nonce,
            String expectedCodeChallenge,
            String issuer,
            String audience,
            Instant expiresAt,
            RSAPrivateKey signingKey,
            String kid
    ) {
        static MockTokenScenario valid(
                String sub,
                String email,
                boolean emailVerified,
                String name,
                String nonce,
                String expectedCodeChallenge
        ) {
            return new MockTokenScenario(
                    sub,
                    email,
                    emailVerified,
                    name,
                    nonce,
                    expectedCodeChallenge,
                    "http://127.0.0.1:" + mockServerPort,
                    TEST_CLIENT_ID,
                    Instant.now().plus(10, ChronoUnit.MINUTES),
                    (RSAPrivateKey) trustedGoogleKeyPair.getPrivate(),
                    TRUSTED_KID
            );
        }
    }
}
