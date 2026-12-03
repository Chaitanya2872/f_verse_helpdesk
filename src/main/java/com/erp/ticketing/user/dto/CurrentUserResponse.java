package com.erp.ticketing.user.dto;

import java.util.List;
import java.util.Set;

/**
 * The signed-in user as the helpdesk sees them.
 *
 * @param permissions       effective helpdesk permission keys (identity-service V52); the UI shows only what these allow
 * @param homeDepartment    the person's identity department (from Fawnix), or null
 * @param headedDepartments helpdesk departments they head - set only with feature.helpdesk.ticket.view.department
 */
public record CurrentUserResponse(Long id, String erpUserId, String email, String name, Set<String> roles,
                                  Set<String> permissions, String homeDepartment,
                                  List<DepartmentRef> headedDepartments) {

    public record DepartmentRef(Long id, String name) {
    }
}
