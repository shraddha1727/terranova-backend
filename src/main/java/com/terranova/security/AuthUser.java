package com.terranova.security;

import com.terranova.model.Role;

/**
 * The authenticated principal stored in the SecurityContext (built from the JWT claims).
 * Controllers receive it via {@code @AuthenticationPrincipal AuthUser user}.
 */
public record AuthUser(String id, String email, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
