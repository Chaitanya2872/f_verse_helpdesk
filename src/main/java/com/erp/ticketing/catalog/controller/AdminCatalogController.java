package com.erp.ticketing.catalog.controller;

import com.erp.ticketing.catalog.dto.DepartmentTicketTypesRequest;
import com.erp.ticketing.catalog.service.CatalogService;
import com.erp.ticketing.ticket.dto.TicketTypeResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Which ticket types each department offers. Under /admin/**, so ROLE_ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/helpdesk/admin/departments/{departmentId}/ticket-types")
public class AdminCatalogController {

    private final CatalogService catalog;

    public AdminCatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<TicketTypeResponse> list(@PathVariable Long departmentId) {
        return catalog.mappedTypes(departmentId);
    }

    @PutMapping
    public List<TicketTypeResponse> replace(@PathVariable Long departmentId,
                                            @Valid @RequestBody DepartmentTicketTypesRequest request) {
        return catalog.setMappedTypes(departmentId, request.ticketTypeIds());
    }
}
