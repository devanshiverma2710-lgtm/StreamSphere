package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.api.AuthResponse;
import com.streamsphere.backend.auth.application.RefreshTokenRotationExecutor.RotationOutcome;
import com.streamsphere.backend.auth.domain.RefreshToken;
import com.streamsphere.backend.auth.domain.RevokedReason;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.security.RefreshCookieService;
import com.streamsphere.backend.auth.security.RefreshTokenProperties;
import com.streamsphere.backend.user.domain.User;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final int MAX_USER_AGENT_LENGTH = 255;
    private static final int MAX_IP_LENGTH = 45;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final HexFormat HEX_FORMAT = HexFormat.of();

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenRotationExecutor rotationExecutor;
    private final RefreshCookieService refreshCookieService;
    private final RefreshTokenProperties properties;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            RefreshTokenRotationExecutor rotationExecutor,
            RefreshCookieService refreshCookieService,
            RefreshTokenProperties properties
    ) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.rotationExecutor = rotationExecutor;
        this.refreshCookieService = refreshCookieService;
        this.properties = properties;
    }

    @Transactional
    public String issueInitialSession(User user, String userAgent, String ipAddress) {
        String rawToken = generateRawToken();
        String tokenHash = hashToken(rawToken);
        Instant now = Instant.now();

        RefreshToken refreshToken = new RefreshToken(
                user,
                UUID.randomUUID(),
                null,
                tokenHash,
                now.plus(properties.ttl()),
                sanitizeUserAgent(userAgent),
                sanitizeIpAddress(ipAddress)
        );
        refreshTokenRepository.save(refreshToken);
        return rawToken;
    }

    /**
     * Rotates the refresh token extracted from the HttpOnly cookie.
     * Intentionally non-transactional so that RotationOutcome commits inside
     * {@link RefreshTokenRotationExecutor#executeRotation} before any exception triggers 401/403.
     */
    public IssuedSession rotate(HttpServletRequest request) {
        String rawToken = switch (refreshCookieService.extractRefreshCookieResult(request)) {
            case RefreshCookieService.CookieLookupResult.Present present -> present.value();
            case RefreshCookieService.CookieLookupResult.Ambiguous ignored ->
                    throw new InvalidRefreshTokenException("Ambiguous duplicate refresh cookies", true);
            case RefreshCookieService.CookieLookupResult.Missing ignored ->
                    throw new InvalidRefreshTokenException("Refresh token cookie is missing", true);
        };

        String presentedHash = hashToken(rawToken);
        String replacementRawToken = generateRawToken();
        String replacementHash = hashToken(replacementRawToken);

        RotationOutcome outcome = rotationExecutor.executeRotation(
                presentedHash,
                replacementRawToken,
                replacementHash,
                sanitizeUserAgent(request.getHeader("User-Agent")),
                sanitizeIpAddress(request.getRemoteAddr())
        );

        return switch (outcome) {
            case RotationOutcome.Rotated rotated ->
                    new IssuedSession(rotated.authResponse(), rotated.rawRefreshToken());
            case RotationOutcome.ReuseDetected ignored ->
                    throw new InvalidRefreshTokenException("Refresh token reuse detected; session revoked", true);
            case RotationOutcome.Expired ignored ->
                    throw new InvalidRefreshTokenException("Refresh token has expired", true);
            case RotationOutcome.Invalid invalid ->
                    throw new InvalidRefreshTokenException(invalid.reason(), true);
            case RotationOutcome.UserDisabled ignored ->
                    throw new AccountDisabledException();
        };
    }

    @Transactional
    public void logout(HttpServletRequest request) {
        refreshCookieService.extractRefreshToken(request).ifPresent(rawToken -> {
            String tokenHash = hashToken(rawToken);
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token ->
                    refreshTokenRepository.revokeActiveTokensInFamily(
                            token.getFamilyId(),
                            RevokedReason.LOGOUT,
                            Instant.now()
                    )
            );
        });
    }

    @Transactional
    public int logoutAll(UUID userId) {
        return refreshTokenRepository.revokeAllActiveTokensForUser(
                userId,
                RevokedReason.LOGOUT_ALL,
                Instant.now()
        );
    }

    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HEX_FORMAT.formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return BASE64_URL_ENCODER.encodeToString(bytes);
    }

    private String sanitizeUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String trimmed = userAgent.trim();
        return trimmed.length() <= MAX_USER_AGENT_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_USER_AGENT_LENGTH);
    }

    private String sanitizeIpAddress(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }
        String trimmed = ipAddress.trim();
        return trimmed.length() <= MAX_IP_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_IP_LENGTH);
    }

    public record IssuedSession(AuthResponse authResponse, String rawRefreshToken) {
    }
}
