package com.erp.ticketing.ticket.dto;

/** {@code parentCategoryId} is set on a subcategory. */
public record CategoryResponse(Long id, String name, Long typeId, Long parentCategoryId, String description,
                               boolean active, int sortOrder) {
}
