package com.erp.ticketing.department.dto;

import jakarta.validation.constraints.NotBlank;

public record DepartmentCreateRequest(
        @NotBlank String departmentName,
        String code,
        String description,
        Long managerId,
        Long slaPolicyId,
        Boolean active,
        String assignmentMode,
        Integer unassignedAlertMinutes,
        /** Identity department name this department serves; blank = not linked. */
        String identityDepartment
) {

    /** The shape before identityDepartment existed. */
    public DepartmentCreateRequest(String departmentName, String code, String description, Long managerId,
                                   Long slaPolicyId, Boolean active, String assignmentMode,
                                   Integer unassignedAlertMinutes) {
        this(departmentName, code, description, managerId, slaPolicyId, active, assignmentMode,
                unassignedAlertMinutes, null);
    }
}
