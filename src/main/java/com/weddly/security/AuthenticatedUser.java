package com.weddly.security;

import com.weddly.auth.entity.Role;
import java.util.Set;
import java.util.UUID;

public record AuthenticatedUser(
        UUID userId,
        String email,
        Set<Role> roles
) {
    public boolean isCoupleOrOrganizer() {
        return roles.contains(Role.COUPLE) || roles.contains(Role.ORGANIZER) || roles.contains(Role.ADMIN);
    }
}
