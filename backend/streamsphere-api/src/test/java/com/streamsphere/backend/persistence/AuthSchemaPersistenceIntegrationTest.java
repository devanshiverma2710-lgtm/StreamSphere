package com.streamsphere.backend.persistence;

import com.streamsphere.backend.auth.application.RoleAssignmentService;
import com.streamsphere.backend.auth.domain.AuthProvider;
import com.streamsphere.backend.auth.domain.ExternalIdentity;
import com.streamsphere.backend.auth.domain.RefreshToken;
import com.streamsphere.backend.auth.domain.RevokedReason;
import com.streamsphere.backend.auth.domain.Role;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.domain.UserCredential;
import com.streamsphere.backend.auth.infrastructure.ExternalIdentityRepository;
import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.infrastructure.RoleRepository;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class AuthSchemaPersistenceIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private ExternalIdentityRepository externalIdentityRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private RoleAssignmentService roleAssignmentService;

    @BeforeEach
    @AfterEach
    void cleanAuthTestData() {
        userRoleRepository.deleteAllInBatch();
        refreshTokenRepository.deleteAllInBatch();
        externalIdentityRepository.deleteAllInBatch();
        userCredentialRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void seedsStandardRolesViaFlywayWithoutFixedUuids() {
        List<Role> roles = roleRepository.findAll();

        assertThat(roles)
                .extracting(Role::getName)
                .containsExactlyInAnyOrder(RoleName.VIEWER, RoleName.CREATOR, RoleName.ADMIN);
        assertThat(roles).allSatisfy(role -> assertThat(role.getId()).isNotNull());
    }

    @Test
    void assignsDefaultViewerRoleAndSupportsIdempotentRoleGrants() {
        User user = userRepository.saveAndFlush(new User("viewer.role@streamsphere.tv", "Viewer User"));

        roleAssignmentService.assignDefaultViewerRole(user);
        roleAssignmentService.assignDefaultViewerRole(user);
        roleAssignmentService.assignRole(user, RoleName.CREATOR);

        List<RoleName> assigned = roleAssignmentService.findRoleNamesForUser(user.getId());
        assertThat(assigned).containsExactlyInAnyOrder(RoleName.VIEWER, RoleName.CREATOR);
    }

    @Test
    void persistsUserCredentialSharingUserPrimaryKey() {
        User user = userRepository.saveAndFlush(new User("cred.user@streamsphere.tv", "Credential User"));
        UserCredential credential = userCredentialRepository.saveAndFlush(
                new UserCredential(user, "$argon2id$v=19$m=16384,t=2,p=1$mockhashvalue")
        );

        assertThat(credential.getUserId()).isEqualTo(user.getId());
        assertThat(credential.getEmailVerifiedAt()).isNull();
        assertThat(credential.getFailedLoginAttempts()).isZero();
        assertThat(credential.getPasswordUpdatedAt()).isNotNull();
        assertThat(credential.getCreatedAt()).isNotNull();
        assertThat(credential.getUpdatedAt()).isNotNull();
    }

    @Test
    void supportsGoogleOnlyUserWithoutCredentialAndEnforcesIdentityUniqueness() {
        User oauthUser = userRepository.saveAndFlush(new User("oauth.only@gmail.com", "OAuth User"));
        User secondUser = userRepository.saveAndFlush(new User("second@gmail.com", "Second User"));

        ExternalIdentity identity = externalIdentityRepository.saveAndFlush(new ExternalIdentity(
                oauthUser,
                AuthProvider.GOOGLE,
                "google-sub-10001",
                "  OAuth.Only@Gmail.com ",
                true
        ));

        assertThat(identity.getId().version()).isEqualTo(7);
        assertThat(identity.getEmailAtLink()).isEqualTo("oauth.only@gmail.com");
        assertThat(userCredentialRepository.findById(oauthUser.getId())).isEmpty();
        assertThat(externalIdentityRepository.findByProviderAndProviderSubject(
                AuthProvider.GOOGLE, "google-sub-10001"
        )).isPresent();

        ExternalIdentity duplicateSub = new ExternalIdentity(
                secondUser,
                AuthProvider.GOOGLE,
                "google-sub-10001",
                "second@gmail.com",
                true
        );
        assertThatThrownBy(() -> externalIdentityRepository.saveAndFlush(duplicateSub))
                .isInstanceOf(DataIntegrityViolationException.class);

        ExternalIdentity secondGoogleForSameUser = new ExternalIdentity(
                oauthUser,
                AuthProvider.GOOGLE,
                "google-sub-99999",
                "other@gmail.com",
                true
        );
        assertThatThrownBy(() -> externalIdentityRepository.saveAndFlush(secondGoogleForSameUser))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void persistsRefreshTokenRotationChainAndRejectsDuplicateHash() {
        User user = userRepository.saveAndFlush(new User("tokens@streamsphere.tv", "Token User"));
        UUID familyId = UUID.randomUUID();
        Instant expiry = Instant.now().plus(14, ChronoUnit.DAYS);
        String rootHash = "a".repeat(64);
        String childHash = "b".repeat(64);

        RefreshToken root = refreshTokenRepository.saveAndFlush(new RefreshToken(
                user,
                familyId,
                null,
                rootHash,
                expiry,
                "Mozilla/5.0",
                "127.0.0.1"
        ));
        root.revoke(RevokedReason.ROTATED, Instant.now());
        root = refreshTokenRepository.saveAndFlush(root);

        RefreshToken child = refreshTokenRepository.saveAndFlush(new RefreshToken(
                user,
                familyId,
                root,
                childHash,
                expiry,
                "Mozilla/5.0",
                "127.0.0.1"
        ));

        assertThat(root.getId().version()).isEqualTo(7);
        assertThat(child.getId().version()).isEqualTo(7);
        assertThat(child.getParent().getId()).isEqualTo(root.getId());
        assertThat(refreshTokenRepository.findByTokenHash(childHash)).isPresent();

        RefreshToken duplicateHash = new RefreshToken(
                user,
                familyId,
                null,
                childHash,
                expiry,
                "Mozilla/5.0",
                "127.0.0.1"
        );
        assertThatThrownBy(() -> refreshTokenRepository.saveAndFlush(duplicateHash))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
