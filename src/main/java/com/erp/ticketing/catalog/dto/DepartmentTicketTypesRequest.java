package com.erp.ticketing.catalog.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The full, ordered list of ticket types a department offers; replaces the previous list. */
public record DepartmentTicketTypesRequest(@NotNull List<Long> ticketTypeIds) {
}
