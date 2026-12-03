package com.erp.ticketing.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Resolves the helpdesk's own roles (REQUESTER, AGENT, MANAGER, ADMIN) for a
 * validated token, and maps them to Spring Security {@code ROLE_*} authorities.
 *
 * <p>identity-service tokens carry platform roles and permission keys, not helpdesk
 * roles, so for those the helpdesk role comes from the permission keys seeded by
 * identity-service migration V35:
 * <ul>
 *   <li>{@code feature.helpdesk.admin} - ADMIN</li>
 *   <li>{@code feature.helpdesk.manage} - MANAGER</li>
 *   <li>{@code feature.helpdesk.agent} - AGENT</li>
 *   <li>{@code module.helpdesk} / {@code page.helpdesk} - REQUESTER</li>
 * </ul>
 * plus ADMIN for the platform's administrative roles. Role names are otherwise
 * ignored for identity tokens, so a custom role someone happens to call "agent"
 * in the roles UI gains nothing by its name.
 *
 * <p>Tokens without a {@code permissions} claim (the RS256 tokens the integration
 * tests mint) keep the original behaviour: their {@code roles} claim already
 * holds helpdesk role names. Unknown strings are ignored rather than fatal.
 */
@Component
public class UserRoleResolver {

    public static final String PERMISSION_ADMIN = "feature.helpdesk.admin";
    public static final String PERMISSION_MANAGE = "feature.helpdesk.manage";
    public static final String PERMISSION_AGENT = "feature.helpdesk.agent";
    public static final String PERMISSION_MODULE = "module.helpdesk";
    public static final String PERMISSION_PAGE = "page.helpdesk";

    private static final Set<String> KNOWN_ROLES = Set.of("REQUESTER", "AGENT", "MANAGER", "ADMIN");

    /** Platform roles that administer the helpdesk without needing a helpdesk grant. */
    private static final Set<String> PLATFORM_ADMIN_ROLES =
            Set.of("ROLE_ADMIN", "ROLE_PLATFORM_SUPER_ADMIN", "ROLE_MASTER");

    /**
     * @param rawRoles    the token's {@code roles} claim
     * @param permissions the token's {@code permissions} claim, or {@code null} when the
     *                    token has none (i.e. it is not an identity-service token)
     */
    public Set<String> resolveRoles(Set<String> rawRoles, Set<String> permissions) {
        Set<String> resolved = new LinkedHashSet<>();
        if (permissions == null) {
            if (rawRoles != null) {
                rawRoles.stream()
                        .map(UserRoleResolver::normalize)
                        .filter(KNOWN_ROLES::contains)
                        .forEach(resolved::add);
            }
            return resolved;
        }

        boolean platformAdmin = rawRoles != null && rawRoles.stream()
                .map(r -> r == null ? "" : r.trim().toUpperCase(Locale.ROOT))
                .anyMatch(PLATFORM_ADMIN_ROLES::contains);
        if (platformAdmin || permissions.contains(PERMISSION_ADMIN)) {
            resolved.add("ADMIN");
        }
        if (permissions.contains(PERMISSION_MANAGE)) {
            resolved.add("MANAGER");
        }
        if (permissions.contains(PERMISSION_AGENT)) {
            resolved.add("AGENT");
        }
        if (!resolved.isEmpty()
                || permissions.contains(PERMISSION_MODULE)
                || permissions.contains(PERMISSION_PAGE)) {
            // Everyone who can open the helpdesk can raise a ticket.
            resolved.add("REQUESTER");
        }
        return resolved;
    }

    /**
     * The effective {@link HelpdeskPermission} keys for a request.
     *
     * <p>Identity tokens: the helpdesk keys in the token (identity has already expanded
     * implications, so {@code feature.helpdesk.admin} arrives with every key), plus every key for
     * a helpdesk ADMIN - which covers the platform administrative roles, whose grant may predate a
     * key. Tokens without a permissions claim (integration tests) derive keys from their helpdesk
     * role names via {@link #permissionsForRoles}.
     */
    public Set<String> resolvePermissions(Set<String> permissions, Set<String> helpdeskRoles) {
        Set<String> resolved = new LinkedHashSet<>();
        if (permissions == null) {
            resolved.addAll(permissionsForRoles(helpdeskRoles));
            return resolved;
        }
        permissions.stream().filter(HelpdeskPermission.ALL::contains).forEach(resolved::add);
        if (helpdeskRoles != null && helpdeskRoles.contains("ADMIN")) {
            resolved.addAll(HelpdeskPermission.ALL);
        }
        // Mirrors identity's implications, for a key granted directly to a user.
        if (resolved.contains(HelpdeskPermission.TICKET_ASSIGN_DEPARTMENT)) {
            resolved.add(HelpdeskPermission.TICKET_VIEW_DEPARTMENT);
        }
        return resolved;
    }

    /**
     * Keys implied by helpdesk role names alone, for tokens that carry no permissions claim - which
     * only exist where {@code app.jwt.local-tokens-enabled} is on (integration tests, local runs).
     * Identity tokens never come through here: their access is exactly their keys.
     * <ul>
     *   <li>ADMIN - every key.</li>
     *   <li>AGENT / MANAGER - a ticket worker: every ticket, assign, reassign and status, plus the
     *       department-head pair, so tests written against the old staff roles keep exercising the
     *       features they are about.</li>
     *   <li>REQUESTER - raise tickets.</li>
     * </ul>
     */
    public static Set<String> permissionsForRoles(Collection<String> helpdeskRoles) {
        Set<String> resolved = new LinkedHashSet<>();
        if (helpdeskRoles == null || helpdeskRoles.isEmpty()) {
            return resolved;
        }
        Set<String> roles = new LinkedHashSet<>();
        helpdeskRoles.forEach(r -> roles.add(normalize(r)));
        if (roles.contains("ADMIN")) {
            resolved.addAll(HelpdeskPermission.ALL);
            return resolved;
        }
        if (roles.contains("AGENT") || roles.contains("MANAGER")) {
            resolved.add(HelpdeskPermission.TICKET_VIEW_ALL);
            resolved.add(HelpdeskPermission.TICKET_ASSIGN);
            resolved.add(HelpdeskPermission.TICKET_REASSIGN);
            resolved.add(HelpdeskPermission.TICKET_STATUS);
            resolved.add(HelpdeskPermission.TICKET_VIEW_DEPARTMENT);
            resolved.add(HelpdeskPermission.TICKET_ASSIGN_DEPARTMENT);
            resolved.add(HelpdeskPermission.DASHBOARD_VIEW);
        }
        if (roles.stream().anyMatch(KNOWN_ROLES::contains)) {
            resolved.add(HelpdeskPermission.TICKET_CREATE);
        }
        return resolved;
    }

    public List<SimpleGrantedAuthority> resolveAuthorities(Collection<String> helpdeskRoles) {
        return resolveAuthorities(helpdeskRoles, Set.of());
    }

    /** {@code ROLE_<role>} for each helpdesk role and {@code PERM_<key>} for each effective permission. */
    public List<SimpleGrantedAuthority> resolveAuthorities(Collection<String> helpdeskRoles, Collection<String> permissionKeys) {
        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
        if (helpdeskRoles != null) {
            helpdeskRoles.stream()
                    .map(UserRoleResolver::normalize)
                    .filter(KNOWN_ROLES::contains)
                    .distinct()
                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                    .forEach(authorities::add);
        }
        if (permissionKeys != null) {
            permissionKeys.stream()
                    .distinct()
                    .map(k -> new SimpleGrantedAuthority(HelpdeskPermission.authority(k)))
                    .forEach(authorities::add);
        }
        return authorities;
    }

    private static String normalize(String role) {
        return role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
    }
}
