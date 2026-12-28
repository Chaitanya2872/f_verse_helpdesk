package com.erp.ticketing.ticket.service;

import com.erp.ticketing.audit.service.AuditService;
import com.erp.ticketing.catalog.service.CatalogService;
import com.erp.ticketing.common.BadRequestException;
import com.erp.ticketing.common.NotFoundException;
import com.erp.ticketing.form.model.FormVersion;
import com.erp.ticketing.form.repository.FormVersionRepository;
import com.erp.ticketing.ticket.dto.CategoryCreateRequest;
import com.erp.ticketing.ticket.dto.CategoryResponse;
import com.erp.ticketing.ticket.dto.CategoryUpdateRequest;
import com.erp.ticketing.ticket.dto.TicketTypeCreateRequest;
import com.erp.ticketing.ticket.dto.TicketTypeResponse;
import com.erp.ticketing.ticket.dto.TicketTypeUpdateRequest;
import com.erp.ticketing.ticket.model.Category;
import com.erp.ticketing.ticket.model.TicketType;
import com.erp.ticketing.ticket.repository.CategoryRepository;
import com.erp.ticketing.ticket.repository.TicketTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin CRUD for ticket types and categories. The existing read endpoints
 * (GET /api/helpdesk/ticket-types, GET /api/helpdesk/categories on ReferenceDataController)
 * are untouched; this service backs only the new /api/helpdesk/admin/** mutation
 * endpoints (AdminTicketTypeController / AdminCategoryController).
 */
@Service
public class AdminReferenceDataService {

    private final TicketTypeRepository ticketTypeRepository;
    private final CategoryRepository categoryRepository;
    private final FormVersionRepository formVersionRepository;
    private final AuditService auditService;
    private final CatalogService catalogService;

    public AdminReferenceDataService(TicketTypeRepository ticketTypeRepository, CategoryRepository categoryRepository,
                                     FormVersionRepository formVersionRepository, AuditService auditService,
                                     CatalogService catalogService) {
        this.formVersionRepository = formVersionRepository;
        this.auditService = auditService;
        this.ticketTypeRepository = ticketTypeRepository;
        this.categoryRepository = categoryRepository;
        this.catalogService = catalogService;
    }

    @Transactional
    public TicketTypeResponse createTicketType(TicketTypeCreateRequest request) {
        TicketType type = new TicketType();
        type.setName(request.name());
        type.setDescription(request.description());
        applyCatalog(type, request.instructions(), request.departmentId(), request.serviceOwnerId(),
                request.lifecycleStatus(), request.audience(), request.keywords(), request.icon(),
                request.defaultConfidentiality());
        type = ticketTypeRepository.save(type);
        // The owning department offers its new type straight away; others are added under Departments.
        catalogService.offer(type.getDepartmentId(), type.getId());
        auditService.recordForCurrentUser("SERVICE_CREATED", "TICKET_TYPE", type.getId(), null, snapshot(type));
        return toResponse(type);
    }

    @Transactional
    public TicketTypeResponse updateTicketType(Long id, TicketTypeUpdateRequest request) {
        TicketType type = ticketTypeRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Ticket type not found: " + id));
        if (request.name() != null) {
            type.setName(request.name());
        }
        if (request.description() != null) {
            type.setDescription(request.description());
        }
        java.util.Map<String, Object> before = snapshot(type);
        applyCatalog(type, request.instructions(), request.departmentId(), request.serviceOwnerId(),
                request.lifecycleStatus(), request.audience(), request.keywords(), request.icon(),
                request.defaultConfidentiality());
        type = ticketTypeRepository.save(type);
        if (request.departmentId() != null) {
            catalogService.offer(request.departmentId(), id);
        }
        auditService.recordForCurrentUser("SERVICE_UPDATED", "TICKET_TYPE", id, before, snapshot(type));
        return toResponse(type);
    }

    @Transactional
    public CategoryResponse createCategory(CategoryCreateRequest request) {
        TicketType ticketType = request.ticketTypeId() != null
                ? ticketTypeRepository.findById(request.ticketTypeId())
                        .orElseThrow(() -> new NotFoundException("Ticket type not found: " + request.ticketTypeId()))
                : ticketTypeRepository.findFirstByDefaultCatalogTrue()
                        .orElseThrow(() -> new BadRequestException("The built-in category catalog is missing (migration V32)"));
        Category category = new Category();
        category.setTicketType(ticketType);
        category.setName(request.name().strip());
        if (request.parentCategoryId() != null) {
            category.setParentCategory(requireParent(ticketType, request.parentCategoryId(), null));
        }
        category.setDescription(request.description());
        category.setActive(request.active() == null || request.active());
        category.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        rejectDuplicate(category);
        category = categoryRepository.save(category);
        auditService.recordForCurrentUser("CATEGORY_CREATED", "CATEGORY", category.getId(), null, snapshot(category));
        return toResponse(category);
    }

    @Transactional
    public CategoryResponse updateCategory(Long id, CategoryUpdateRequest request) {
        Category category = getRequiredCategory(id);
        java.util.Map<String, Object> before = snapshot(category);
        if (request.name() != null && !request.name().isBlank()) {
            category.setName(request.name().strip());
        }
        if (request.parentCategoryId() != null) {
            category.setParentCategory(requireParent(category.getTicketType(), request.parentCategoryId(), category));
        }
        if (request.description() != null) {
            category.setDescription(request.description());
        }
        if (request.active() != null) {
            category.setActive(request.active());
        }
        if (request.sortOrder() != null) {
            category.setSortOrder(request.sortOrder());
        }
        rejectDuplicate(category);
        category = categoryRepository.save(category);
        auditService.recordForCurrentUser("CATEGORY_UPDATED", "CATEGORY", id, before, snapshot(category));
        return toResponse(category);
    }

    /** A subcategory's parent: a top-level category of the same type, and not the category itself. */
    private Category requireParent(TicketType type, Long parentId, Category self) {
        Category parent = getRequiredCategory(parentId);
        if (!java.util.Objects.equals(parent.getTicketType().getId(), type.getId())) {
            throw new BadRequestException("A subcategory must belong to a category of the same ticket type");
        }
        if (parent.getParentCategory() != null) {
            throw new BadRequestException("Subcategories go one level deep: '" + parent.getName() + "' is already a subcategory");
        }
        if (self != null) {
            if (java.util.Objects.equals(parent.getId(), self.getId())) {
                throw new BadRequestException("A category cannot be its own parent");
            }
            boolean hasChildren = categoryRepository.findByTicketType_Id(type.getId()).stream()
                    .anyMatch(c -> c.getParentCategory() != null
                            && java.util.Objects.equals(c.getParentCategory().getId(), self.getId()));
            if (hasChildren) {
                throw new BadRequestException("'" + self.getName() + "' has subcategories, so it cannot become one");
            }
        }
        return parent;
    }

    /** Guide 16: no two categories with the same name at the same level of the same type. */
    private void rejectDuplicate(Category category) {
        Long parentId = category.getParentCategory() != null ? category.getParentCategory().getId() : null;
        boolean duplicate = categoryRepository.findByTicketType_Id(category.getTicketType().getId()).stream()
                .filter(c -> !java.util.Objects.equals(c.getId(), category.getId()))
                .filter(c -> java.util.Objects.equals(c.getParentCategory() != null ? c.getParentCategory().getId() : null, parentId))
                .anyMatch(c -> c.getName().equalsIgnoreCase(category.getName()));
        if (duplicate) {
            throw new BadRequestException("'" + category.getName() + "' already exists here");
        }
    }

    private java.util.Map<String, Object> snapshot(Category c) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("name", c.getName());
        m.put("ticketTypeId", c.getTicketType().getId());
        m.put("parentCategoryId", c.getParentCategory() != null ? c.getParentCategory().getId() : null);
        m.put("active", c.isActive());
        m.put("sortOrder", c.getSortOrder());
        return m;
    }

    private Category getRequiredCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Category not found: " + id));
    }

    private void applyCatalog(TicketType type, String instructions, Long departmentId, Long serviceOwnerId,
                              String lifecycle, String audience, String keywords, String icon,
                              String defaultConfidentiality) {
        if (instructions != null) {
            type.setInstructions(instructions);
        }
        if (departmentId != null) {
            type.setDepartmentId(departmentId);
        }
        if (serviceOwnerId != null) {
            type.setServiceOwnerId(serviceOwnerId);
        }
        if (lifecycle != null) {
            try {
                type.setLifecycleStatus(TicketType.Lifecycle.valueOf(lifecycle.trim().toUpperCase()));
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("lifecycleStatus must be DRAFT, PUBLISHED, RETIRED or ARCHIVED");
            }
        }
        if (audience != null) {
            try {
                type.setAudience(TicketType.Audience.valueOf(audience.trim().toUpperCase()));
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("audience must be ALL, EMPLOYEE or CUSTOMER");
            }
        }
        if (keywords != null) {
            type.setKeywords(keywords);
        }
        if (icon != null) {
            type.setIcon(icon);
        }
        if (defaultConfidentiality != null) {
            try {
                type.setDefaultConfidentiality(com.erp.ticketing.ticket.model.Confidentiality
                        .valueOf(defaultConfidentiality.trim().toUpperCase()));
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("defaultConfidentiality must be STANDARD, RESTRICTED or CONFIDENTIAL");
            }
        }
    }

    private java.util.Map<String, Object> snapshot(TicketType t) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("name", t.getName());
        m.put("description", t.getDescription());
        m.put("departmentId", t.getDepartmentId());
        m.put("serviceOwnerId", t.getServiceOwnerId());
        m.put("lifecycleStatus", t.getLifecycleStatus().name());
        m.put("audience", t.getAudience().name());
        m.put("keywords", t.getKeywords());
        m.put("defaultConfidentiality", t.getDefaultConfidentiality().name());
        return m;
    }

    private TicketTypeResponse toResponse(TicketType type) {
        return toResponse(type, formVersionRepository
                .findByTicketTypeIdAndStatus(type.getId(), FormVersion.Status.PUBLISHED).isPresent());
    }

    public static TicketTypeResponse toResponse(TicketType type, boolean hasForm) {
        return new TicketTypeResponse(type.getId(), type.getName(), type.getDescription(), type.getInstructions(),
                type.getDepartmentId(), type.getServiceOwnerId(), type.getLifecycleStatus().name(),
                type.getAudience().name(), type.getKeywords(), type.getIcon(),
                type.getDefaultConfidentiality().name(), hasForm);
    }

    private CategoryResponse toResponse(Category category) {
        return CatalogService.toResponse(category);
    }
}
