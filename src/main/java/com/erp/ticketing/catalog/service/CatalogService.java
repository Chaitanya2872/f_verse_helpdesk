package com.erp.ticketing.catalog.service;

import com.erp.ticketing.audit.service.AuditService;
import com.erp.ticketing.catalog.dto.CatalogDepartmentResponse;
import com.erp.ticketing.catalog.model.DepartmentTicketType;
import com.erp.ticketing.catalog.repository.DepartmentTicketTypeRepository;
import com.erp.ticketing.common.BadRequestException;
import com.erp.ticketing.common.NotFoundException;
import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.form.model.FormVersion;
import com.erp.ticketing.form.repository.FormVersionRepository;
import com.erp.ticketing.ticket.dto.CategoryResponse;
import com.erp.ticketing.ticket.dto.TicketTypeResponse;
import com.erp.ticketing.ticket.model.Category;
import com.erp.ticketing.ticket.model.TicketType;
import com.erp.ticketing.ticket.repository.CategoryRepository;
import com.erp.ticketing.ticket.repository.TicketTypeRepository;
import com.erp.ticketing.ticket.service.AdminReferenceDataService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The department-wise ticket catalog: Department -> Ticket Type -> Category -> optional Subcategory.
 *
 * <p>Requesters are offered only active departments, the PUBLISHED types each department offers, and active
 * categories. {@link #validateSelection} applies the same rules on the server when a ticket is created, so a
 * hand-built request cannot combine a department with a type it does not offer, or a category of another type.
 */
@Service
public class CatalogService {

    private final DepartmentRepository departments;
    private final DepartmentTicketTypeRepository mappings;
    private final TicketTypeRepository types;
    private final CategoryRepository categories;
    private final FormVersionRepository forms;
    private final AuditService auditService;

    public CatalogService(DepartmentRepository departments, DepartmentTicketTypeRepository mappings,
                          TicketTypeRepository types, CategoryRepository categories, FormVersionRepository forms,
                          AuditService auditService) {
        this.departments = departments;
        this.mappings = mappings;
        this.types = types;
        this.categories = categories;
        this.forms = forms;
        this.auditService = auditService;
    }

    // ------------------------------------------------------------------ requester-facing catalog

    /** Active departments that offer at least one published ticket type, by name. */
    @Transactional(readOnly = true)
    public List<CatalogDepartmentResponse> departments() {
        return departments.findByActiveTrueOrderByDepartmentNameAsc().stream()
                .filter(d -> !publishedTypes(d.getId()).isEmpty())
                .map(d -> new CatalogDepartmentResponse(d.getId(), d.getDepartmentName(), d.getCode(), d.getDescription()))
                .toList();
    }

    /** The published ticket types an active department offers, in the department's order. */
    @Transactional(readOnly = true)
    public List<TicketTypeResponse> ticketTypes(Long departmentId) {
        Department department = requireDepartment(departmentId);
        if (!department.isActive()) {
            return List.of();
        }
        return publishedTypes(departmentId).stream().map(this::toResponse).toList();
    }

    /** Active top-level categories of a published type. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> categories(Long typeId) {
        TicketType type = types.findById(typeId).orElseThrow(() -> new NotFoundException("Ticket type not found: " + typeId));
        if (type.getLifecycleStatus() != TicketType.Lifecycle.PUBLISHED) {
            return List.of();
        }
        return categories.findByTicketType_IdAndParentCategoryIsNullAndActiveTrueOrderBySortOrderAscNameAsc(typeId)
                .stream().map(CatalogService::toResponse).toList();
    }

    /** The category-only form's choices: active top-level categories of the built-in default-catalog type. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> defaultCategories() {
        return types.findFirstByDefaultCatalogTrue()
                .map(type -> categories(type.getId()))
                .orElse(List.of());
    }

    /** Ticket Settings → Categories: every category of the default-catalog type, subcategories and inactive ones too. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> allDefaultCategories() {
        return types.findFirstByDefaultCatalogTrue()
                .map(type -> categories.findByTicketType_Id(type.getId()).stream()
                        .sorted(java.util.Comparator.comparingInt(Category::getSortOrder).thenComparing(Category::getName))
                        .map(CatalogService::toResponse)
                        .toList())
                .orElse(List.of());
    }

    /** Active subcategories of an active category; empty when it has none. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> subcategories(Long categoryId) {
        Category category = categories.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Category not found: " + categoryId));
        if (!category.isActive()) {
            return List.of();
        }
        return categories.findByParentCategory_IdAndActiveTrueOrderBySortOrderAscNameAsc(categoryId)
                .stream().map(CatalogService::toResponse).toList();
    }

    // ------------------------------------------------------------------ server-side validation

    /**
     * Rejects a selection the catalog does not offer. {@code department} may be null (the legacy path, where
     * routing picks the department); {@code category} and {@code subcategory} may be null.
     */
    public void validateSelection(Department department, TicketType type, Category category, Category subcategory) {
        if (department != null) {
            if (!department.isActive()) {
                throw new BadRequestException("'" + department.getDepartmentName() + "' is not accepting new tickets");
            }
            if (!mappings.existsByDepartmentIdAndTicketTypeId(department.getId(), type.getId())) {
                throw new BadRequestException("'" + type.getName() + "' is not offered by " + department.getDepartmentName());
            }
        }
        validateCategory(type, category, subcategory);
    }

    /** Category must be an active top-level category of the type; subcategory an active child of it. */
    public static void validateCategory(TicketType type, Category category, Category subcategory) {
        if (category != null) {
            if (!Objects.equals(category.getTicketType().getId(), type.getId())) {
                throw new BadRequestException("Category '" + category.getName() + "' does not belong to " + type.getName());
            }
            if (category.getParentCategory() != null) {
                throw new BadRequestException("'" + category.getName() + "' is a subcategory; choose its category instead");
            }
            if (!category.isActive()) {
                throw new BadRequestException("Category '" + category.getName() + "' is no longer offered");
            }
        }
        if (subcategory != null) {
            if (category == null) {
                throw new BadRequestException("A subcategory needs its category");
            }
            if (subcategory.getParentCategory() == null
                    || !Objects.equals(subcategory.getParentCategory().getId(), category.getId())) {
                throw new BadRequestException("Subcategory '" + subcategory.getName() + "' does not belong to "
                        + category.getName());
            }
            if (!subcategory.isActive()) {
                throw new BadRequestException("Subcategory '" + subcategory.getName() + "' is no longer offered");
            }
        }
    }

    // ------------------------------------------------------------------ admin: department -> type mapping

    /** Every type the department offers, whatever its lifecycle, in the department's order. */
    @Transactional(readOnly = true)
    public List<TicketTypeResponse> mappedTypes(Long departmentId) {
        requireDepartment(departmentId);
        Map<Long, TicketType> byId = types.findAll().stream().collect(Collectors.toMap(TicketType::getId, Function.identity()));
        return mappings.findByDepartmentIdOrderBySortOrderAscTicketTypeIdAsc(departmentId).stream()
                .map(m -> byId.get(m.getTicketTypeId()))
                .filter(Objects::nonNull)
                .map(this::toResponse)
                .toList();
    }

    /** Replaces the department's offered types with {@code ticketTypeIds}, in that order. */
    @Transactional
    public List<TicketTypeResponse> setMappedTypes(Long departmentId, List<Long> ticketTypeIds) {
        requireDepartment(departmentId);
        Set<Long> ordered = new LinkedHashSet<>(ticketTypeIds);
        ordered.remove(null);
        for (Long typeId : ordered) {
            if (!types.existsById(typeId)) {
                throw new NotFoundException("Ticket type not found: " + typeId);
            }
        }
        List<DepartmentTicketType> existing = mappings.findByDepartmentIdOrderBySortOrderAscTicketTypeIdAsc(departmentId);
        List<Long> before = existing.stream().map(DepartmentTicketType::getTicketTypeId).toList();
        // Through the entities, not a bulk delete: re-adding a kept type must insert, not update a stale entity.
        mappings.deleteAll(existing);
        mappings.flush();
        List<DepartmentTicketType> rows = new ArrayList<>();
        int order = 1;
        for (Long typeId : ordered) {
            rows.add(new DepartmentTicketType(departmentId, typeId, order++));
        }
        mappings.saveAll(rows);
        auditService.recordForCurrentUser("DEPARTMENT_TYPES_SET", "DEPARTMENT", departmentId,
                Map.of("ticketTypeIds", before), Map.of("ticketTypeIds", List.copyOf(ordered)));
        return mappedTypes(departmentId);
    }

    /** Makes the department offer the type, after its existing ones. Used when an admin creates a type for it. */
    @Transactional
    public void offer(Long departmentId, Long typeId) {
        if (departmentId == null || mappings.existsByDepartmentIdAndTicketTypeId(departmentId, typeId)) {
            return;
        }
        int next = mappings.findByDepartmentIdOrderBySortOrderAscTicketTypeIdAsc(departmentId).stream()
                .mapToInt(DepartmentTicketType::getSortOrder).max().orElse(0) + 1;
        mappings.save(new DepartmentTicketType(departmentId, typeId, next));
    }

    // ------------------------------------------------------------------ helpers

    private List<TicketType> publishedTypes(Long departmentId) {
        List<DepartmentTicketType> rows = mappings.findByDepartmentIdOrderBySortOrderAscTicketTypeIdAsc(departmentId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, TicketType> byId = types.findAllById(rows.stream().map(DepartmentTicketType::getTicketTypeId).toList())
                .stream().collect(Collectors.toMap(TicketType::getId, Function.identity()));
        return rows.stream()
                .map(r -> byId.get(r.getTicketTypeId()))
                .filter(t -> t != null && t.getLifecycleStatus() == TicketType.Lifecycle.PUBLISHED)
                .toList();
    }

    private Department requireDepartment(Long id) {
        return departments.findById(id).orElseThrow(() -> new NotFoundException("Department not found: " + id));
    }

    private TicketTypeResponse toResponse(TicketType type) {
        return AdminReferenceDataService.toResponse(type,
                forms.findByTicketTypeIdAndStatus(type.getId(), FormVersion.Status.PUBLISHED).isPresent());
    }

    public static CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getTicketType().getId(),
                c.getParentCategory() != null ? c.getParentCategory().getId() : null,
                c.getDescription(), c.isActive(), c.getSortOrder());
    }
}
