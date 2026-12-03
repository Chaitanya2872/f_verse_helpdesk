package com.erp.ticketing.security;

import java.util.Set;

/**
 * The authenticated principal resolved from a validated JWT (see
 * {@link JwtAuthenticationFilter}). This is a plain value object, not a JPA
 * entity - {@code erpUserId} is the stable login key (JWT subject) used to
 * look up/create the corresponding {@link com.erp.ticketing.user.model.User}.
 *
 * <p>{@code roles} are the helpdesk roles (REQUESTER/AGENT/MANAGER/ADMIN), still used by the
 * backend-only features; {@code permissions} are the effective {@link HelpdeskPermission} keys,
 * which decide ticket visibility, assignment, status changes, the dashboard and the settings.
 */
public record ErpUserPrincipal(String erpUserId, String email, String name, Set<String> roles, Set<String> permissions) {

    public ErpUserPrincipal {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    /** A principal with roles only; its permissions are derived the way a token without a permissions claim is. */
    public ErpUserPrincipal(String erpUserId, String email, String name, Set<String> roles) {
        this(erpUserId, email, name, roles, UserRoleResolver.permissionsForRoles(roles));
    }

    public boolean has(String permission) {
        return permissions.contains(permission);
    }

    public boolean hasAny(String... keys) {
        for (String key : keys) {
            if (permissions.contains(key)) {
                return true;
            }
        }
        return false;
    }
}
