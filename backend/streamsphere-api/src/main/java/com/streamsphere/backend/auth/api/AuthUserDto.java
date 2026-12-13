package com.streamsphere.backend.auth.api;

import com.streamsphere.backend.auth.domain.RoleName;
import com.streamsphere.backend.user.domain.User;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public record AuthUserDto(
        UUID id,
        String email,
        String displayName,
        String status,
        List<String> roles
) {
    public static AuthUserDto from(User user, Collection<RoleName> roles) {
        List<String> roleNames = roles.stream()
                .map(RoleName::name)
                .distinct()
                .sorted()
                .toList();
        return new AuthUserDto(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getStatus().name(),
                roleNames
        );
    }
}
