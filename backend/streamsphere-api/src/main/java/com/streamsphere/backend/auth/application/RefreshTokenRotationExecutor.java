package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.api.AuthResponse;
import com.streamsphere.backend.auth.api.AuthUserDto;
import com.streamsphere.backend.auth.domain.RefreshToken;
import com.streamsphere.backend.auth.domain.RevokedReason;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.auth.security.RefreshTokenProperties;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Executes refresh-token rotation under PostgreSQL pessimistic row locking (SELECT ... FOR UPDATE).
 * Returns typed outcomes rather than throwing exceptions inside the transaction so that security
 * revocations (such as REUSE_DETECTED family revocation) always commit cleanly before an HTTP
 * 401/403 response is produced.
 */
@Service
public class RefreshTokenRotationExecutor {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenRotationExecutor.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final RoleAssignmentService roleAssignmentService;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenProperties properties;

    public RefreshTokenRotationExecutor(
            RefreshTokenRepository refreshTokenRepository,
            RoleAssignmentService roleAssignmentService,
            JwtTokenService jwtTokenService,
            RefreshTokenProperties properties
    ) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.roleAssignmentService = roleAssignmentService;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
    }

    @Transactional
    public RotationOutcome executeRotation(
            String presentedTokenHash,
            String replacementRawToken,
            String replacementTokenHash,
            String userAgent,
            String ipAddress
    ) {
        RefreshToken existing = refreshTokenRepository.findByTokenHashForUpdate(presentedTokenHash)
                .orElse(null);

        if (existing == null) {
            return RotationOutcome.invalid("Invalid refresh token");
        }

        Instant now = Instant.now();

        if (existing.getRevokedAt() != null) {
            int revokedCount = refreshTokenRepository.revokeActiveTokensInFamily(
                    existing.getFamilyId(),
                    RevokedReason.REUSE_DETECTED,
                    now
            );
            log.warn(
                    "Refresh token reuse detected for familyId={} (priorReason={}, newlyRevokedTokens={})",
                    existing.getFamilyId(),
                    existing.getRevokedReason(),
                    revokedCount
            );
            return RotationOutcome.reuseDetected(existing.getFamilyId());
        }

        User user = existing.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeAllActiveTokensForUser(
                    user.getId(),
                    RevokedReason.ADMIN_REVOKED,
                    now
            );
            return RotationOutcome.userDisabled();
        }

        if (!existing.getExpiresAt().isAfter(now)) {
            return RotationOutcome.expired();
        }

        existing.revoke(RevokedReason.ROTATED, now);
        refreshTokenRepository.saveAndFlush(existing);

        RefreshToken replacement = new RefreshToken(
                user,
                existing.getFamilyId(),
                existing,
                replacementTokenHash,
                now.plus(properties.ttl()),
                userAgent,
                ipAddress
        );
        refreshTokenRepository.save(replacement);

        List<RoleName> roles = roleAssignmentService.findRoleNamesForUser(user.getId());
        String accessToken = jwtTokenService.generateAccessToken(user, roles);
        AuthResponse authResponse = new AuthResponse(
                accessToken,
                "Bearer",
                jwtTokenService.getAccessTokenExpiresInSeconds(),
                AuthUserDto.from(user, roles)
        );

        return RotationOutcome.rotated(authResponse, replacementRawToken);
    }

    public sealed interface RotationOutcome permits
            RotationOutcome.Rotated,
            RotationOutcome.ReuseDetected,
            RotationOutcome.Expired,
            RotationOutcome.UserDisabled,
            RotationOutcome.Invalid {

        record Rotated(AuthResponse authResponse, String rawRefreshToken) implements RotationOutcome {
        }

        record ReuseDetected(UUID familyId) implements RotationOutcome {
        }

        record Expired() implements RotationOutcome {
        }

        record UserDisabled() implements RotationOutcome {
        }

        record Invalid(String reason) implements RotationOutcome {
        }

        static RotationOutcome rotated(AuthResponse authResponse, String rawRefreshToken) {
            return new Rotated(authResponse, rawRefreshToken);
        }

        static RotationOutcome reuseDetected(UUID familyId) {
            return new ReuseDetected(familyId);
        }

        static RotationOutcome expired() {
            return new Expired();
        }

        static RotationOutcome userDisabled() {
            return new UserDisabled();
        }

        static RotationOutcome invalid(String reason) {
            return new Invalid(reason);
        }
    }
}
