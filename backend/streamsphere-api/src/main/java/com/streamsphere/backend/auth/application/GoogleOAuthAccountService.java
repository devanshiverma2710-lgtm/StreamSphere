package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.domain.AuthProvider;
import com.streamsphere.backend.auth.domain.ExternalIdentity;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.infrastructure.ExternalIdentityRepository;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class GoogleOAuthAccountService {

    private static final int MAX_DISPLAY_NAME_LENGTH = 80;
    private static final int MAX_AVATAR_URL_LENGTH = 512;

    private final UserRepository userRepository;
    private final ExternalIdentityRepository externalIdentityRepository;
    private final RoleAssignmentService roleAssignmentService;
    private final RefreshTokenService refreshTokenService;
    private final JwtTokenService jwtTokenService;

    public GoogleOAuthAccountService(
            UserRepository userRepository,
            ExternalIdentityRepository externalIdentityRepository,
            RoleAssignmentService roleAssignmentService,
            RefreshTokenService refreshTokenService,
            JwtTokenService jwtTokenService
    ) {
        this.userRepository = userRepository;
        this.externalIdentityRepository = externalIdentityRepository;
        this.roleAssignmentService = roleAssignmentService;
        this.refreshTokenService = refreshTokenService;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional
    public GoogleLoginResult completeLogin(
            VerifiedGoogleIdentity identity,
            String userAgent,
            String ipAddress
    ) {
        ExternalIdentity existingIdentity = externalIdentityRepository
                .findByProviderAndProviderSubject(AuthProvider.GOOGLE, identity.subject())
                .orElse(null);

        if (existingIdentity != null) {
            User user = existingIdentity.getUser();
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new GoogleOAuthFlowException("account_disabled", "StreamSphere account is not active");
            }
            return issueStreamSphereSession(user, userAgent, ipAddress);
        }

        String normalizedEmail = User.normalizeEmail(identity.email());
        if (normalizedEmail == null || normalizedEmail.isBlank()) {
            throw new GoogleOAuthFlowException("invalid_id_token", "Google account email is missing");
        }

        // Never auto-link an existing StreamSphere account solely by matching email.
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new GoogleOAuthFlowException(
                    "account_exists",
                    "An account with this email already exists; sign in and link Google from settings"
            );
        }

        User newUser = new User(normalizedEmail, resolveDisplayName(identity.displayName(), normalizedEmail));
        String avatarUrl = sanitizeAvatarUrl(identity.avatarUrl());
        if (avatarUrl != null) {
            newUser.setAvatarUrl(avatarUrl);
        }

        try {
            newUser = userRepository.saveAndFlush(newUser);
        } catch (DataIntegrityViolationException ex) {
            throw new GoogleOAuthFlowException(
                    "account_exists",
                    "An account with this email already exists; sign in and link Google from settings"
            );
        }

        ExternalIdentity linkedIdentity = new ExternalIdentity(
                newUser,
                AuthProvider.GOOGLE,
                identity.subject(),
                normalizedEmail,
                true
        );
        try {
            externalIdentityRepository.saveAndFlush(linkedIdentity);
        } catch (DataIntegrityViolationException ex) {
            throw new GoogleOAuthFlowException(
                    "identity_already_linked",
                    "This Google identity is already linked to a StreamSphere account"
            );
        }

        roleAssignmentService.assignDefaultViewerRole(newUser);
        return issueStreamSphereSession(newUser, userAgent, ipAddress);
    }

    @Transactional
    public void completeLink(UUID authenticatedUserId, VerifiedGoogleIdentity identity) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new GoogleOAuthFlowException("account_disabled", "Account not found"));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new GoogleOAuthFlowException("account_disabled", "StreamSphere account is not active");
        }

        if (externalIdentityRepository.existsByUserIdAndProvider(user.getId(), AuthProvider.GOOGLE)) {
            throw new GoogleOAuthFlowException(
                    "provider_already_linked",
                    "A Google account is already linked to this StreamSphere account"
            );
        }

        ExternalIdentity existingSubject = externalIdentityRepository
                .findByProviderAndProviderSubject(AuthProvider.GOOGLE, identity.subject())
                .orElse(null);

        if (existingSubject != null) {
            if (!existingSubject.getUser().getId().equals(user.getId())) {
                throw new GoogleOAuthFlowException(
                        "identity_already_linked",
                        "This Google account is already linked to another StreamSphere account"
                );
            }
            return;
        }

        String normalizedEmail = User.normalizeEmail(identity.email());
        ExternalIdentity newLink = new ExternalIdentity(
                user,
                AuthProvider.GOOGLE,
                identity.subject(),
                normalizedEmail,
                true
        );
        try {
            externalIdentityRepository.saveAndFlush(newLink);
        } catch (DataIntegrityViolationException ex) {
            throw new GoogleOAuthFlowException(
                    "identity_already_linked",
                    "This Google account is already linked to another StreamSphere account"
            );
        }
    }

    @Transactional(readOnly = true)
    public void assertCanInitiateLink(UUID authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(AccountDisabledException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }
        if (externalIdentityRepository.existsByUserIdAndProvider(user.getId(), AuthProvider.GOOGLE)) {
            throw new GoogleOAuthFlowException(
                    "provider_already_linked",
                    "A Google account is already linked to this StreamSphere account"
            );
        }
    }

    private GoogleLoginResult issueStreamSphereSession(User user, String userAgent, String ipAddress) {
        List<RoleName> roles = roleAssignmentService.findRoleNamesForUser(user.getId());
        String accessToken = jwtTokenService.generateAccessToken(user, roles);
        String rawRefreshToken = refreshTokenService.issueInitialSession(user, userAgent, ipAddress);
        return new GoogleLoginResult(user.getId(), accessToken, rawRefreshToken);
    }

    private String resolveDisplayName(String fullName, String normalizedEmail) {
        String candidate = fullName != null ? fullName.trim() : "";
        if (candidate.isEmpty()) {
            int atIndex = normalizedEmail.indexOf('@');
            candidate = atIndex > 0 ? normalizedEmail.substring(0, atIndex) : "StreamSphere User";
        }
        return candidate.length() <= MAX_DISPLAY_NAME_LENGTH
                ? candidate
                : candidate.substring(0, MAX_DISPLAY_NAME_LENGTH);
    }

    private String sanitizeAvatarUrl(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return null;
        }
        String trimmed = avatarUrl.trim();
        if (trimmed.length() > MAX_AVATAR_URL_LENGTH) {
            return null;
        }
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
            return null;
        }
        return trimmed;
    }

    public record VerifiedGoogleIdentity(
            String subject,
            String email,
            String displayName,
            String avatarUrl
    ) {
    }

    public record GoogleLoginResult(
            UUID userId,
            String accessToken,
            String rawRefreshToken
    ) {
    }
}
