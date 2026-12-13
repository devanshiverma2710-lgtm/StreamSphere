package com.streamsphere.backend.auth.infrastructure;

import com.streamsphere.backend.auth.domain.Role;
import com.streamsphere.backend.auth.domain.RoleName;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    Optional<Role> findByName(RoleName name);
}
