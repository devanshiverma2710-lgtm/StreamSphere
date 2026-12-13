package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.api.AuthResponse;
import com.streamsphere.backend.auth.api.AuthUserDto;
import com.streamsphere.backend.auth.api.LoginRequest;
import com.streamsphere.backend.auth.api.RegisterRequest;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.domain.UserCredential;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserCredentialRepository userCredentialRepository;
    private final RoleAssignmentService roleAssignmentService;
    private final LoginAttemptService loginAttemptService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            UserCredentialRepository userCredentialRepository,
            RoleAssignmentService roleAssignmentService,
            LoginAttemptService loginAttemptService,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            RefreshTokenService refreshTokenService
    ) {
        this.userRepository = userRepository;
        this.userCredentialRepository = userCredentialRepository;
        this.roleAssignmentService = roleAssignmentService;
        this.loginAttemptService = loginAttemptService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.dummyPasswordHash = passwordEncoder.encode("streamsphere-timing-dummy-" + UUID.randomUUID());
    }

    @Transactional
    public RefreshTokenService.IssuedSession register(
            RegisterRequest request,
            String userAgent,
            String ipAddress
    ) {
        String normalizedEmail = User.normalizeEmail(request.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateEmailException("An account with this email already exists");
        }

        User user = new User(normalizedEmail, request.displayName());
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateEmailException("An account with this email already exists");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        userCredentialRepository.save(new UserCredential(user, passwordHash));
        roleAssignmentService.assignDefaultViewerRole(user);

        List<RoleName> roles = List.of(RoleName.VIEWER);
        String rawRefreshToken = refreshTokenService.issueInitialSession(user, userAgent, ipAddress);
        return new RefreshTokenService.IssuedSession(buildAuthResponse(user, roles), rawRefreshToken);
    }

    public RefreshTokenService.IssuedSession login(
            LoginRequest request,
            String userAgent,
            String ipAddress
    ) {
        String normalizedEmail = User.normalizeEmail(request.email());
        User user = userRepository.findByEmail(normalizedEmail).orElse(null);

        if (user == null) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw new InvalidCredentialsException();
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }

        UserCredential credential = userCredentialRepository.findById(user.getId()).orElse(null);
        if (credential == null) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw new InvalidCredentialsException();
        }

        Instant lockedUntil = credential.getLockedUntil();
        if (lockedUntil != null && lockedUntil.isAfter(Instant.now())) {
            throw new AccountLockedException(lockedUntil);
        }

        if (!passwordEncoder.matches(request.password(), credential.getPasswordHash())) {
            loginAttemptService.recordFailedAttempt(user.getId());
            throw new InvalidCredentialsException();
        }

        loginAttemptService.resetAttempts(user.getId());
        List<RoleName> roles = roleAssignmentService.findRoleNamesForUser(user.getId());
        String rawRefreshToken = refreshTokenService.issueInitialSession(user, userAgent, ipAddress);
        return new RefreshTokenService.IssuedSession(buildAuthResponse(user, roles), rawRefreshToken);
    }

    @Transactional(readOnly = true)
    public AuthUserDto getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(InvalidCredentialsException::new);

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }

        List<RoleName> roles = roleAssignmentService.findRoleNamesForUser(user.getId());
        return AuthUserDto.from(user, roles);
    }

    private AuthResponse buildAuthResponse(User user, List<RoleName> roles) {
        String accessToken = jwtTokenService.generateAccessToken(user, roles);
        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtTokenService.getAccessTokenExpiresInSeconds(),
                AuthUserDto.from(user, roles)
        );
    }
}
