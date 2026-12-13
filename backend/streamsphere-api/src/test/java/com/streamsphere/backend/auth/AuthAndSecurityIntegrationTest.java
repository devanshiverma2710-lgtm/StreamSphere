package com.streamsphere.backend.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.streamsphere.backend.auth.application.RoleAssignmentService;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.domain.UserCredential;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.auth.security.JwtKeyProvider;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Import(AuthAndSecurityIntegrationTest.RoleProbeController.class)
class AuthAndSecurityIntegrationTest {

    @RestController
    @RequestMapping("/api/v1/test-rbac")
    static class RoleProbeController {

        @GetMapping("/viewer")
        @PreAuthorize("hasRole('VIEWER')")
        public String viewerOnly() {
            return "viewer-ok";
        }

        @GetMapping("/creator")
        @PreAuthorize("hasRole('CREATOR')")
        public String creatorOnly() {
            return "creator-ok";
        }

        @GetMapping("/admin")
        @PreAuthorize("hasRole('ADMIN')")
        public String adminOnly() {
            return "admin-ok";
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private RoleAssignmentService roleAssignmentService;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JwtKeyProvider jwtKeyProvider;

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
    void registersUserHashesWithArgon2idAssignsViewerAndRejectsDuplicateEmail() throws Exception {
        String registerPayload = """
                {
                  "email": "  Alice.Builder@Example.COM ",
                  "password": "StrongPassword!123",
                  "displayName": "  Alice Builder ",
                  "roles": ["ADMIN"]
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(900))
                .andExpect(jsonPath("$.user.email").value("alice.builder@example.com"))
                .andExpect(jsonPath("$.user.displayName").value("Alice Builder"))
                .andExpect(jsonPath("$.user.roles[0]").value("VIEWER"))
                .andExpect(jsonPath("$.user.roles.length()").value(1))
                .andReturn();

        JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsString());
        String accessToken = body.get("accessToken").asString();
        UUID userId = UUID.fromString(body.get("user").get("id").asString());

        assertThat(userId.version()).isEqualTo(7);

        UserCredential credential = userCredentialRepository.findById(userId).orElseThrow();
        assertThat(credential.getPasswordHash()).startsWith("$argon2id$");
        assertThat(credential.getPasswordHash()).doesNotContain("StrongPassword!123");

        Jwt decoded = jwtDecoder.decode(accessToken);
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("streamsphere-api");
        assertThat(decoded.getAudience()).containsExactly("streamsphere-web");
        assertThat(decoded.getHeaders().get("kid")).isEqualTo(jwtKeyProvider.getActiveKeyId());
        assertThat(decoded.getId()).isNotBlank();
        assertThat(decoded.getClaimAsStringList("roles")).containsExactly("VIEWER");

        mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "alice.builder@example.com",
                                  "password": "AnotherPassword!123",
                                  "displayName": "Duplicate"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void persistsFailedAttemptsDespite401LocksAccountAndResetsOnValidLogin() throws Exception {
        registerTestUser("lockout@streamsphere.tv", "CorrectPass!99", "Lockout User");
        User user = userRepository.findByEmail("lockout@streamsphere.tv").orElseThrow();

        // 1st failed attempt -> 401, counter must persist as 1
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "LOCKOUT@streamsphere.tv", "password": "WrongPassword1"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        UserCredential afterOneFailure = userCredentialRepository.findById(user.getId()).orElseThrow();
        assertThat(afterOneFailure.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(afterOneFailure.getLockedUntil()).isNull();

        // Unknown email returns same generic 401
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "nonexistent@streamsphere.tv", "password": "WrongPassword1"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        // 4 concurrent failed attempts (total = 5 -> hits maxFailedAttempts threshold)
        int concurrentAttempts = 4;
        try (ExecutorService executor = Executors.newFixedThreadPool(concurrentAttempts)) {
            CountDownLatch startGate = new CountDownLatch(1);
            List<Future<Integer>> futures = java.util.stream.IntStream.range(0, concurrentAttempts)
                    .mapToObj(i -> executor.submit(() -> {
                        startGate.await();
                        return mockMvc.perform(post("/api/v1/auth/login")
                                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("""
                                                {"email": "lockout@streamsphere.tv", "password": "WrongPassword2"}
                                                """))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    }))
                    .toList();
            startGate.countDown();
            for (Future<Integer> future : futures) {
                assertThat(future.get()).isEqualTo(401);
            }
        }

        UserCredential afterFiveFailures = userCredentialRepository.findById(user.getId()).orElseThrow();
        assertThat(afterFiveFailures.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(afterFiveFailures.getLockedUntil()).isAfter(Instant.now());

        // Even with the CORRECT password, locked account returns 423 Locked
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "lockout@streamsphere.tv", "password": "CorrectPass!99"}
                                """))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        // Simulate lockout expiration and verify successful login resets failed counter
        afterFiveFailures.setLockedUntil(Instant.now().minusSeconds(10));
        userCredentialRepository.saveAndFlush(afterFiveFailures);

        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "lockout@streamsphere.tv", "password": "CorrectPass!99"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        UserCredential afterSuccess = userCredentialRepository.findById(user.getId()).orElseThrow();
        assertThat(afterSuccess.getFailedLoginAttempts()).isZero();
        assertThat(afterSuccess.getLockedUntil()).isNull();
    }

    @Test
    void rejectsSuspendedUserOnLogin() throws Exception {
        registerTestUser("suspended@streamsphere.tv", "ValidPass!123", "Suspended User");
        User user = userRepository.findByEmail("suspended@streamsphere.tv").orElseThrow();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "suspended@streamsphere.tv", "password": "ValidPass!123"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void enforcesJwtAuthenticationAndRoleAuthorities() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        String registerBody = registerTestUser("rbac@streamsphere.tv", "RbacPass!123", "RBAC User");
        JsonNode json = jsonMapper.readTree(registerBody);
        String viewerToken = json.get("accessToken").asString();
        UUID userId = UUID.fromString(json.get("user").get("id").asString());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("rbac@streamsphere.tv"))
                .andExpect(jsonPath("$.roles[0]").value("VIEWER"));

        mockMvc.perform(get("/api/v1/test-rbac/viewer")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/test-rbac/creator")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/test-rbac/admin")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        User user = userRepository.findById(userId).orElseThrow();
        roleAssignmentService.assignRole(user, RoleName.CREATOR);
        String creatorToken = jwtTokenService.generateAccessToken(
                user,
                roleAssignmentService.findRoleNamesForUser(userId)
        );

        mockMvc.perform(get("/api/v1/test-rbac/creator")
                        .header("Authorization", "Bearer " + creatorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/test-rbac/admin")
                        .header("Authorization", "Bearer " + creatorToken))
                .andExpect(status().isForbidden());

        roleAssignmentService.assignRole(user, RoleName.ADMIN);
        String adminToken = jwtTokenService.generateAccessToken(
                user,
                roleAssignmentService.findRoleNamesForUser(userId)
        );
        mockMvc.perform(get("/api/v1/test-rbac/admin")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsJwtWithWrongIssuerAudienceExpiredTimestampOrUnknownKid() throws Exception {
        registerTestUser("jwtval@streamsphere.tv", "JwtPass!123", "JWT Validator");
        User user = userRepository.findByEmail("jwtval@streamsphere.tv").orElseThrow();

        var signingKey = jwtKeyProvider.getSigningJwkSet().getKeys().getFirst().toRSAKey();
        String validKid = jwtKeyProvider.getActiveKeyId();
        Instant now = Instant.now();

        // 1. Wrong issuer
        String wrongIssuerToken = signCustomJwt(
                signingKey.toRSAPrivateKey(), validKid, "wrong-issuer", "streamsphere-web",
                user.getId(), now.plus(10, ChronoUnit.MINUTES)
        );
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized());

        // 2. Wrong audience
        String wrongAudienceToken = signCustomJwt(
                signingKey.toRSAPrivateKey(), validKid, "streamsphere-api", "wrong-audience",
                user.getId(), now.plus(10, ChronoUnit.MINUTES)
        );
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + wrongAudienceToken))
                .andExpect(status().isUnauthorized());

        // 3. Expired token (> 30s skew)
        String expiredToken = signCustomJwt(
                signingKey.toRSAPrivateKey(), validKid, "streamsphere-api", "streamsphere-web",
                user.getId(), now.minus(2, ChronoUnit.MINUTES)
        );
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        // 4. Unknown kid signed by an untrusted key
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair unknownPair = kpg.generateKeyPair();
        String unknownKidToken = signCustomJwt(
                (java.security.interfaces.RSAPrivateKey) unknownPair.getPrivate(),
                "unknown-kid",
                "streamsphere-api",
                "streamsphere-web",
                user.getId(),
                now.plus(10, ChronoUnit.MINUTES)
        );
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + unknownKidToken))
                .andExpect(status().isUnauthorized());
    }

    private String registerTestUser(String email, String password, String displayName) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s",
                                  "displayName": "%s"
                                }
                                """.formatted(email, password, displayName)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static String signCustomJwt(
            java.security.interfaces.RSAPrivateKey privateKey,
            String kid,
            String issuer,
            String audience,
            UUID userId,
            Instant expiresAt
    ) throws Exception {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(userId.toString())
                .audience(List.of(audience))
                .issueTime(Date.from(Instant.now().minus(5, ChronoUnit.MINUTES)))
                .expirationTime(Date.from(expiresAt))
                .claim("roles", List.of("VIEWER"))
                .build();
        SignedJWT signedJwt = new SignedJWT(header, claims);
        signedJwt.sign(new RSASSASigner(privateKey));
        return signedJwt.serialize();
    }
}
