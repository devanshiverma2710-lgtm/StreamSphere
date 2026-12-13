package com.streamsphere.backend.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class JwtKeyRotationIntegrationTest {

    private static final KeyPair RETIRED_KEY_V0 = generateKeyPair();
    private static final KeyPair PREVIOUS_KEY_V1 = generateKeyPair();
    private static final KeyPair ACTIVE_KEY_V2 = generateKeyPair();

    @DynamicPropertySource
    static void registerRotatedKeys(DynamicPropertyRegistry registry) {
        registry.add("streamsphere.security.jwt.allow-ephemeral-dev-key", () -> "false");
        registry.add("streamsphere.security.jwt.active-key-id", () -> "key-v2");
        registry.add("streamsphere.security.jwt.active-private-key-pem", () -> toPrivatePem(ACTIVE_KEY_V2));
        registry.add("streamsphere.security.jwt.active-public-key-pem", () -> toPublicPem(ACTIVE_KEY_V2));
        registry.add("streamsphere.security.jwt.previous-public-keys[0].kid", () -> "key-v1");
        registry.add("streamsphere.security.jwt.previous-public-keys[0].public-key-pem", () -> toPublicPem(PREVIOUS_KEY_V1));
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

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
        userRoleRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void acceptsActiveAndPreviousKeysButRejectsRetiredKey() throws Exception {
        User user = userRepository.saveAndFlush(new User("rotation@streamsphere.tv", "Rotation User"));

        // 1. Active key v2 works
        String activeToken = jwtTokenService.generateAccessToken(user, List.of(RoleName.VIEWER));
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + activeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("rotation@streamsphere.tv"));

        // 2. Previous key v1 (still inside verification set during rotation window) works
        String previousToken = signWithKey(PREVIOUS_KEY_V1, "key-v1", user.getId());
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + previousToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("rotation@streamsphere.tv"));

        // 3. Retired key v0 (removed from previousPublicKeys) is rejected with 401
        String retiredToken = signWithKey(RETIRED_KEY_V0, "key-v0", user.getId());
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + retiredToken))
                .andExpect(status().isUnauthorized());

        // 4. Valid signature with mismatched/unknown kid is also rejected with 401
        String unknownKidWithOldKey = signWithKey(PREVIOUS_KEY_V1, "key-unknown", user.getId());
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + unknownKidWithOldKey))
                .andExpect(status().isUnauthorized());
    }

    private static String signWithKey(KeyPair keyPair, String kid, UUID userId) throws Exception {
        Instant now = Instant.now();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(UUID.randomUUID().toString())
                .issuer("streamsphere-api")
                .subject(userId.toString())
                .audience(List.of("streamsphere-web"))
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(10, ChronoUnit.MINUTES)))
                .claim("roles", List.of("VIEWER"))
                .build();
        SignedJWT signedJwt = new SignedJWT(header, claims);
        signedJwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
        return signedJwt.serialize();
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String toPublicPem(KeyPair keyPair) {
        String encoded = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + encoded + "\n-----END PUBLIC KEY-----";
    }

    private static String toPrivatePem(KeyPair keyPair) {
        String encoded = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + encoded + "\n-----END PRIVATE KEY-----";
    }
}
