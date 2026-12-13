package com.streamsphere.backend.auth.infrastructure;

import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.auth.domain.UserRole;
import com.streamsphere.backend.auth.domain.UserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    @Query("SELECT ur.role.name FROM UserRole ur WHERE ur.user.id = :userId")
    List<RoleName> findRoleNamesByUserId(@Param("userId") UUID userId);
}
