package com.insureflow.common.security;

import java.security.Principal;

/**
 * Authenticated user identity extracted from a validated JWT.
 */
public record UserPrincipal(
        Long userId,
        String username,
        String email,
        Role role
) implements Principal {

    @Override
    public String getName() {
        return username;
    }

    public boolean isStaff() {
        return role == Role.ADJUSTER || role == Role.ADMIN;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
