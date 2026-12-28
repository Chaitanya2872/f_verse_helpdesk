package com.erp.ticketing.catalog.controller;

import com.erp.ticketing.catalog.dto.CatalogDepartmentResponse;
import com.erp.ticketing.catalog.service.CatalogService;
import com.erp.ticketing.ticket.dto.CategoryResponse;
import com.erp.ticketing.ticket.dto.TicketTypeResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The ticket form's cascading choices: Department -> Ticket Type -> Category -> optional Subcategory.
 * Open to every signed-in role; it lists only what is offered for new tickets.
 */
@RestController
@RequestMapping("/api/helpdesk/catalog")
public class CatalogController {

    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/departments")
    public List<CatalogDepartmentResponse> departments() {
        return catalog.departments();
    }

    @GetMapping("/departments/{id}/ticket-types")
    public List<TicketTypeResponse> ticketTypes(@PathVariable Long id) {
        return catalog.ticketTypes(id);
    }

    @GetMapping("/ticket-types/{id}/categories")
    public List<CategoryResponse> categories(@PathVariable Long id) {
        return catalog.categories(id);
    }

    /** The category-only ticket form: active top-level categories. */
    @GetMapping("/categories")
    public List<CategoryResponse> defaultCategories() {
        return catalog.defaultCategories();
    }

    @GetMapping("/categories/{id}/subcategories")
    public List<CategoryResponse> subcategories(@PathVariable Long id) {
        return catalog.subcategories(id);
    }
}
