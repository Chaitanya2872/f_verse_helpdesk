package com.erp.ticketing.ticket.controller;

import com.erp.ticketing.catalog.service.CatalogService;
import com.erp.ticketing.ticket.dto.CategoryCreateRequest;
import com.erp.ticketing.ticket.dto.CategoryResponse;
import com.erp.ticketing.ticket.dto.CategoryUpdateRequest;
import com.erp.ticketing.ticket.service.AdminReferenceDataService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Ticket Settings → Categories. Under /api/helpdesk/admin/categories/**, which SecurityConfig gives to the
 * Ticket Types &amp; Categories settings permission.
 */
@RestController
@RequestMapping("/api/helpdesk/admin/categories")
public class AdminCategoryController {

    private final AdminReferenceDataService adminReferenceDataService;
    private final CatalogService catalogService;

    public AdminCategoryController(AdminReferenceDataService adminReferenceDataService, CatalogService catalogService) {
        this.adminReferenceDataService = adminReferenceDataService;
        this.catalogService = catalogService;
    }

    /** Every category and subcategory of the category-only form, inactive ones included. */
    @GetMapping
    public List<CategoryResponse> list() {
        return catalogService.allDefaultCategories();
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminReferenceDataService.createCategory(request));
    }

    @PutMapping("/{id}")
    public CategoryResponse update(@PathVariable Long id, @RequestBody CategoryUpdateRequest request) {
        return adminReferenceDataService.updateCategory(id, request);
    }
}
