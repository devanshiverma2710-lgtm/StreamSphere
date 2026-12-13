package com.streamsphere.backend.auth.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stateless OAuth2 AuthorizationRequest repository storing state, PKCE code_verifier,
 * OIDC nonce, and login/link flow metadata in an AES-256-GCM encrypted HttpOnly cookie,
 * paired with a single-use state nonce registry to reject callback replays.
 */
public class StatelessOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String FLOW_CONTEXT_REQUEST_ATTRIBUTE =
            StatelessOAuth2AuthorizationRequestRepository.class.getName() + ".FLOW_CONTEXT";

    private static final Logger log = LoggerFactory.getLogger(StatelessOAuth2AuthorizationRequestRepository.class);
    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final byte[] GCM_AAD = "streamsphere-oauth2-state".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

    private final GoogleOAuthProperties properties;
    private final JsonMapper jsonMapper;
    private final SecretKey encryptionKey;
    private final ConcurrentHashMap<String, Instant> activeStates = new ConcurrentHashMap<>();

    public StatelessOAuth2AuthorizationRequestRepository(
            GoogleOAuthProperties properties,
            JsonMapper jsonMapper
    ) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.encryptionKey = resolveEncryptionKey(properties);
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        DecryptedEnvelope envelope = readAndDecryptEnvelope(request);
        if (envelope == null) {
            return null;
        }
        String queryState = request.getParameter(OAuth2ParameterNames.STATE);
        if (queryState == null || !constantTimeEquals(envelope.stored().state(), queryState)) {
            return null;
        }
        if (envelope.stored().expiresAtEpochMillis() < Instant.now().toEpochMilli()) {
            return null;
        }
        if (!activeStates.containsKey(envelope.stored().state())) {
            return null;
        }
        return envelope.authorizationRequest();
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (authorizationRequest == null) {
            clearAuthorizationRequestCookie(response);
            return;
        }
        saveWithFlowContext(
                authorizationRequest,
                OAuthFlowContext.FlowType.LOGIN,
                null,
                response
        );
    }

    public void saveLinkAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest,
            UUID authenticatedUserId,
            HttpServletResponse response
    ) {
        if (authorizationRequest == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Authorization request and authenticatedUserId are required for linking");
        }
        saveWithFlowContext(
                authorizationRequest,
                OAuthFlowContext.FlowType.LINK,
                authenticatedUserId,
                response
        );
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        clearAuthorizationRequestCookie(response);
        purgeExpiredStates();

        DecryptedEnvelope envelope = readAndDecryptEnvelope(request);
        if (envelope == null) {
            return null;
        }

        String queryState = request.getParameter(OAuth2ParameterNames.STATE);
        if (queryState == null || !constantTimeEquals(envelope.stored().state(), queryState)) {
            return null;
        }

        Instant now = Instant.now();
        if (envelope.stored().expiresAtEpochMillis() < now.toEpochMilli()) {
            activeStates.remove(envelope.stored().state());
            return null;
        }

        Instant trackedExpiry = activeStates.remove(envelope.stored().state());
        if (trackedExpiry == null || trackedExpiry.isBefore(now)) {
            return null;
        }

        request.setAttribute(FLOW_CONTEXT_REQUEST_ATTRIBUTE, envelope.flowContext());
        return envelope.authorizationRequest();
    }

    public void clearAuthorizationRequestCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(properties.stateCookieName(), "")
                .httpOnly(true)
                .secure(Boolean.TRUE.equals(properties.stateCookieSecure()))
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void saveWithFlowContext(
            OAuth2AuthorizationRequest authRequest,
            OAuthFlowContext.FlowType flowType,
            UUID linkUserId,
            HttpServletResponse response
    ) {
        purgeExpiredStates();

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.stateTtl());

        String registrationId = authRequest.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        String codeVerifier = authRequest.getAttribute(PkceParameterNames.CODE_VERIFIER);
        String nonce = authRequest.getAttribute(OidcParameterNames.NONCE);

        Object challengeObj = authRequest.getAdditionalParameters().get(PkceParameterNames.CODE_CHALLENGE);
        Object challengeMethodObj = authRequest.getAdditionalParameters().get(PkceParameterNames.CODE_CHALLENGE_METHOD);
        Object nonceHashObj = authRequest.getAdditionalParameters().get(OidcParameterNames.NONCE);

        StoredOAuthRequest payload = new StoredOAuthRequest(
                authRequest.getAuthorizationUri(),
                authRequest.getClientId(),
                authRequest.getRedirectUri(),
                authRequest.getScopes().stream().sorted().toList(),
                authRequest.getState(),
                authRequest.getAuthorizationRequestUri(),
                registrationId,
                codeVerifier,
                challengeObj != null ? challengeObj.toString() : null,
                challengeMethodObj != null ? challengeMethodObj.toString() : null,
                nonce,
                nonceHashObj != null ? nonceHashObj.toString() : null,
                flowType.name(),
                linkUserId != null ? linkUserId.toString() : null,
                issuedAt.toEpochMilli(),
                expiresAt.toEpochMilli()
        );

        String encryptedCookieValue = encryptPayload(payload);
        activeStates.put(authRequest.getState(), expiresAt);

        ResponseCookie cookie = ResponseCookie.from(properties.stateCookieName(), encryptedCookieValue)
                .httpOnly(true)
                .secure(Boolean.TRUE.equals(properties.stateCookieSecure()))
                .sameSite("Lax")
                .path("/")
                .maxAge(properties.stateTtl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private DecryptedEnvelope readAndDecryptEnvelope(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }

        int count = 0;
        String cookieValue = null;
        for (Cookie cookie : cookies) {
            if (properties.stateCookieName().equals(cookie.getName())) {
                count++;
                cookieValue = cookie.getValue();
            }
        }

        if (count != 1 || cookieValue == null || cookieValue.isBlank()) {
            return null;
        }

        StoredOAuthRequest stored = decryptPayload(cookieValue);
        if (stored == null || stored.state() == null || stored.flowType() == null) {
            return null;
        }

        try {
            OAuthFlowContext.FlowType flowType = OAuthFlowContext.FlowType.valueOf(stored.flowType());
            UUID linkUserId = stored.linkUserId() != null ? UUID.fromString(stored.linkUserId()) : null;
            if (flowType == OAuthFlowContext.FlowType.LINK && linkUserId == null) {
                return null;
            }

            Map<String, Object> attributes = new HashMap<>();
            if (stored.registrationId() != null) {
                attributes.put(OAuth2ParameterNames.REGISTRATION_ID, stored.registrationId());
            }
            if (stored.codeVerifier() != null) {
                attributes.put(PkceParameterNames.CODE_VERIFIER, stored.codeVerifier());
            }
            if (stored.nonce() != null) {
                attributes.put(OidcParameterNames.NONCE, stored.nonce());
            }

            Map<String, Object> additionalParams = new HashMap<>();
            if (stored.codeChallenge() != null) {
                additionalParams.put(PkceParameterNames.CODE_CHALLENGE, stored.codeChallenge());
            }
            if (stored.codeChallengeMethod() != null) {
                additionalParams.put(PkceParameterNames.CODE_CHALLENGE_METHOD, stored.codeChallengeMethod());
            }
            if (stored.nonceHash() != null) {
                additionalParams.put(OidcParameterNames.NONCE, stored.nonceHash());
            }

            OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(stored.authorizationUri())
                    .clientId(stored.clientId())
                    .redirectUri(stored.redirectUri())
                    .scopes(stored.scopes() != null ? Set.copyOf(stored.scopes()) : Set.of())
                    .state(stored.state())
                    .authorizationRequestUri(stored.authorizationRequestUri())
                    .attributes(attrs -> attrs.putAll(attributes))
                    .additionalParameters(params -> params.putAll(additionalParams))
                    .build();

            OAuthFlowContext flowContext = new OAuthFlowContext(
                    flowType,
                    linkUserId,
                    stored.state(),
                    Instant.ofEpochMilli(stored.issuedAtEpochMillis()),
                    Instant.ofEpochMilli(stored.expiresAtEpochMillis())
            );
            return new DecryptedEnvelope(stored, authRequest, flowContext);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String encryptPayload(StoredOAuthRequest payload) {
        try {
            byte[] jsonBytes = jsonMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
            byte[] iv = new byte[GCM_IV_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(GCM_AAD);
            byte[] cipherBytes = cipher.doFinal(jsonBytes);

            byte[] combined = new byte[iv.length + cipherBytes.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherBytes, 0, combined, iv.length, cipherBytes.length);
            return BASE64_URL_ENCODER.encodeToString(combined);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt OAuth authorization state", ex);
        }
    }

    private StoredOAuthRequest decryptPayload(String encoded) {
        try {
            byte[] combined = BASE64_URL_DECODER.decode(encoded);
            if (combined.length <= GCM_IV_BYTES) {
                return null;
            }
            byte[] iv = new byte[GCM_IV_BYTES];
            byte[] cipherBytes = new byte[combined.length - GCM_IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_BYTES);
            System.arraycopy(combined, GCM_IV_BYTES, cipherBytes, 0, cipherBytes.length);

            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(GCM_AAD);
            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return jsonMapper.readValue(new String(plainBytes, StandardCharsets.UTF_8), StoredOAuthRequest.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private void purgeExpiredStates() {
        Instant now = Instant.now();
        activeStates.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static SecretKey resolveEncryptionKey(GoogleOAuthProperties properties) {
        String secret = properties.stateEncryptionSecret();
        if (secret != null && !secret.isBlank()) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] keyBytes = digest.digest(secret.trim().getBytes(StandardCharsets.UTF_8));
                return new SecretKeySpec(keyBytes, "AES");
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("SHA-256 unavailable", ex);
            }
        }

        if (Boolean.TRUE.equals(properties.allowEphemeralDevKey())) {
            log.warn("Generating ephemeral AES-256 key for OAuth2 state cookie encryption in dev/test mode.");
            try {
                KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
                keyGenerator.init(256, SECURE_RANDOM);
                return keyGenerator.generateKey();
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("AES key generator unavailable", ex);
            }
        }

        throw new IllegalStateException(
                "streamsphere.security.oauth2.state-encryption-secret must be configured outside dev/test profiles"
        );
    }

    private record StoredOAuthRequest(
            String authorizationUri,
            String clientId,
            String redirectUri,
            List<String> scopes,
            String state,
            String authorizationRequestUri,
            String registrationId,
            String codeVerifier,
            String codeChallenge,
            String codeChallengeMethod,
            String nonce,
            String nonceHash,
            String flowType,
            String linkUserId,
            long issuedAtEpochMillis,
            long expiresAtEpochMillis
    ) {
    }

    private record DecryptedEnvelope(
            StoredOAuthRequest stored,
            OAuth2AuthorizationRequest authorizationRequest,
            OAuthFlowContext flowContext
    ) {
    }
}
