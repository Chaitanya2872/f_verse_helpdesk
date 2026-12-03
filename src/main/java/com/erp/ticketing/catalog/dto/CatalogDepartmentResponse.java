package com.erp.ticketing.catalog.dto;

/** A department a requester can raise a ticket with: active and offering at least one published ticket type. */
public record CatalogDepartmentResponse(Long id, String name, String code, String description) {
}
