package com.erp.ticketing.security;

import java.util.Set;

/**
 * The helpdesk's permission keys, seeded by identity-service migration V52. A request's effective
 * keys are resolved once per request by {@link UserRoleResolver#resolvePermissions} and carried on
 * {@link ErpUserPrincipal}; each is also a Spring authority {@code PERM_<key>} so URL rules in
 * SecurityConfig can name them.
 *
 * <p>Seeing your own tickets (raised by or assigned to you) and moving the status of a ticket
 * assigned to you need no key.
 */
public final class HelpdeskPermission {

    public static final String TICKET_CREATE = "feature.helpdesk.ticket.create";
    /** Department head: every ticket whose department is linked to the head's identity department. */
    public static final String TICKET_VIEW_DEPARTMENT = "feature.helpdesk.ticket.view.department";
    /** Department head: assign and reassign their department's tickets. */
    public static final String TICKET_ASSIGN_DEPARTMENT = "feature.helpdesk.ticket.assign.department";
    public static final String TICKET_VIEW_ALL = "feature.helpdesk.ticket.view.all";
    /** Assign an unassigned ticket, and triage it (priority, category, department). */
    public static final String TICKET_ASSIGN = "feature.helpdesk.ticket.assign";
    public static final String TICKET_REASSIGN = "feature.helpdesk.ticket.reassign";
    public static final String TICKET_STATUS = "feature.helpdesk.ticket.status";
    public static final String DASHBOARD_VIEW = "feature.helpdesk.dashboard.view";
    public static final String SETTINGS_DEPARTMENTS = "feature.helpdesk.settings.departments";
    public static final String SETTINGS_TICKET_TYPES = "feature.helpdesk.settings.ticket_types";
    public static final String SETTINGS_SLA = "feature.helpdesk.settings.sla";
    public static final String SETTINGS_NOTIFICATIONS = "feature.helpdesk.settings.notifications";
    public static final String SETTINGS_ROUTING = "feature.helpdesk.settings.routing";

    public static final Set<String> ALL = Set.of(
            TICKET_CREATE, TICKET_VIEW_DEPARTMENT, TICKET_ASSIGN_DEPARTMENT, TICKET_VIEW_ALL,
            TICKET_ASSIGN, TICKET_REASSIGN, TICKET_STATUS, DASHBOARD_VIEW,
            SETTINGS_DEPARTMENTS, SETTINGS_TICKET_TYPES, SETTINGS_SLA, SETTINGS_NOTIFICATIONS, SETTINGS_ROUTING);

    public static final Set<String> SETTINGS = Set.of(
            SETTINGS_DEPARTMENTS, SETTINGS_TICKET_TYPES, SETTINGS_SLA, SETTINGS_NOTIFICATIONS, SETTINGS_ROUTING);

    /** The Spring authority a key is published as. */
    public static String authority(String key) {
        return "PERM_" + key;
    }

    private HelpdeskPermission() {
    }
}
