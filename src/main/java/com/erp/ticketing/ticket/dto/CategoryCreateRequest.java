package com.erp.ticketing.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** {@code parentCategoryId} makes it a subcategory of that top-level category. active defaults to true. */
public record CategoryCreateRequest(@NotNull Long ticketTypeId, @NotBlank String name, Long parentCategoryId,
                                    String description, Boolean active, Integer sortOrder) {
}
