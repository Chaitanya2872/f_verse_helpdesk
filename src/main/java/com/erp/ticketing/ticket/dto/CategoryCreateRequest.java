package com.erp.ticketing.ticket.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * {@code parentCategoryId} makes it a subcategory of that top-level category. active defaults to true.
 * Without {@code ticketTypeId} the category goes to the category-only form's built-in type.
 */
public record CategoryCreateRequest(Long ticketTypeId, @NotBlank String name, Long parentCategoryId,
                                    String description, Boolean active, Integer sortOrder) {
}
