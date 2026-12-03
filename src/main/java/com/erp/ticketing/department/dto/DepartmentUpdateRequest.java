package com.erp.ticketing.department.dto;

/**
 * All fields are optional - a null field means "leave unchanged", matching the
 * same partial-update convention used by {@code TicketUpdateRequest}. There is
 * no support for explicitly clearing {@code description}/{@code managerId}/
 * {@code slaPolicyId} back to null with this simple representation (see
 * TicketUpdateRequest's javadoc for the same tradeoff).
 */
public record DepartmentUpdateRequest(
        String departmentName,
        String code,
        String description,
        Long managerId,
        Long slaPolicyId,
        Boolean active,
        /** MANUAL, ROUND_ROBIN or LEAST_LOADED. */
        String assignmentMode,
        /** Minutes before an unassigned-ticket alert; 0 turns the alert off. */
        Integer unassignedAlertMinutes,
        /** Identity department name this department serves; an empty string unlinks it. */
        String identityDepartment
) {

    /** The shape before identityDepartment existed. */
    public DepartmentUpdateRequest(String departmentName, String code, String description, Long managerId,
                                   Long slaPolicyId, Boolean active, String assignmentMode,
                                   Integer unassignedAlertMinutes) {
        this(departmentName, code, description, managerId, slaPolicyId, active, assignmentMode,
                unassignedAlertMinutes, null);
    }
}
