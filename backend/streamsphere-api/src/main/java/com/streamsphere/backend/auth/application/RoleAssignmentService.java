package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.domain.Role;
import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.domain.UserRole;
import com.streamsphere.backend.auth.domain.UserRoleId;
import com.streamsphere.backend.auth.infrastructure.RoleRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.user.domain.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Resolves Flyway-seeded roles by {@link RoleName} and handles idempotent
 * initial and privilege role assignments without hardcoded role UUIDs.
 */
@Service
public class RoleAssignmentService {

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;

    public RoleAssignmentService(
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository
    ) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Transactional
    public void assignDefaultViewerRole(User user) {
        assignRole(user, RoleName.VIEWER);
    }

    @Transactional
    public void assignRole(User user, RoleName roleName) {
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new IllegalStateException(
                        "Seeded role not found in database: " + roleName
                ));

        UserRoleId userRoleId = new UserRoleId(user.getId(), role.getId());
        if (!userRoleRepository.existsById(userRoleId)) {
            userRoleRepository.save(new UserRole(user, role));
        }
    }

    @Transactional(readOnly = true)
    public List<RoleName> findRoleNamesForUser(UUID userId) {
        return userRoleRepository.findRoleNamesByUserId(userId);
    }
}
