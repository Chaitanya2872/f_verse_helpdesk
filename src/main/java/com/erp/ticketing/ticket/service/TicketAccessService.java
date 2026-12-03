package com.erp.ticketing.ticket.service;

import com.erp.ticketing.common.NotFoundException;
import com.erp.ticketing.department.service.HomeDepartmentService;
import com.erp.ticketing.security.ErpUserPrincipal;
import com.erp.ticketing.security.HelpdeskPermission;
import com.erp.ticketing.ticket.model.Confidentiality;
import com.erp.ticketing.ticket.model.Ticket;
import com.erp.ticketing.ticket.model.TicketAccessGrant;
import com.erp.ticketing.ticket.model.TicketWatcher;
import com.erp.ticketing.ticket.repository.TicketAccessGrantRepository;
import com.erp.ticketing.ticket.repository.TicketWatcherRepository;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.service.UserService;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The single place that decides who may see a ticket.
 *
 * <ul>
 *   <li>Everyone sees the tickets they raised (requested or created) and the tickets assigned to
 *       them, whatever their confidentiality, plus STANDARD tickets they watch and any ticket they
 *       hold an explicit access grant for.</li>
 *   <li>{@code feature.helpdesk.ticket.view.department} (department heads) adds the STANDARD and
 *       RESTRICTED tickets of the helpdesk departments linked to the person's identity department
 *       (see {@link HomeDepartmentService}).</li>
 *   <li>{@code feature.helpdesk.ticket.view.all} adds every STANDARD ticket.</li>
 *   <li>CONFIDENTIAL tickets never open by permission - only to the people above by name, or a grant.</li>
 * </ul>
 * Membership of a helpdesk department no longer grants visibility; it only feeds automatic
 * assignment. Anything the caller cannot see is reported as not found, never forbidden, so a
 * guessed ID reveals nothing.
 */
@Service
public class TicketAccessService {

    private final TicketAccessGrantRepository grantRepository;
    private final UserService userService;
    private final TicketWatcherRepository watcherRepository;
    private final HomeDepartmentService homeDepartmentService;

    public TicketAccessService(TicketAccessGrantRepository grantRepository,
                               UserService userService,
                               TicketWatcherRepository watcherRepository,
                               HomeDepartmentService homeDepartmentService) {
        this.grantRepository = grantRepository;
        this.userService = userService;
        this.watcherRepository = watcherRepository;
        this.homeDepartmentService = homeDepartmentService;
    }

    /** An unexpired explicit access grant. */
    public boolean hasActiveGrant(Ticket ticket, User user) {
        return grantRepository.hasActiveGrant(ticket.getId(), user.getId(), java.time.Instant.now());
    }

    /** Watchers see STANDARD tickets only; restricted ones need a grant. */
    private boolean watchesStandard(Ticket ticket, User user) {
        return ticket.getConfidentiality() == Confidentiality.STANDARD
                && watcherRepository.existsByTicketIdAndUserId(ticket.getId(), user.getId());
    }

    /**
     * Visibility of whoever is making the current request, so reports and dashboards can count only
     * tickets that person may see. Outside a request (no authenticated principal) nothing is filtered,
     * which only internal jobs ever rely on.
     */
    public Specification<Ticket> currentVisibility() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ErpUserPrincipal principal) {
            return visibleTo(principal, userService.getOrCreateCurrentUser(principal));
        }
        return Specification.where(null);
    }

    /**
     * True for callers holding none of the helpdesk staff roles. Still used by the backend-only
     * features (internal notes, relations, confidentiality on create); ticket visibility and
     * changes are decided by permission keys instead.
     */
    public boolean isRequesterOnly(ErpUserPrincipal principal) {
        Set<String> roles = principal.roles();
        return roles.stream().noneMatch(r ->
                "AGENT".equalsIgnoreCase(r) || "MANAGER".equalsIgnoreCase(r) || "ADMIN".equalsIgnoreCase(r));
    }

    public boolean canView(Ticket ticket, ErpUserPrincipal principal, User user) {
        if (isRequesterOrCreator(ticket, user) || isAssignee(ticket, user) || watchesStandard(ticket, user)) {
            return true;
        }
        if (hasActiveGrant(ticket, user)) {
            return true;
        }
        Confidentiality confidentiality = ticket.getConfidentiality();
        if (confidentiality == Confidentiality.STANDARD && principal.has(HelpdeskPermission.TICKET_VIEW_ALL)) {
            return true;
        }
        return confidentiality != Confidentiality.CONFIDENTIAL && inHeadedDepartment(ticket, principal, user);
    }

    public void assertVisible(Ticket ticket, ErpUserPrincipal principal, User user) {
        if (!canView(ticket, principal, user)) {
            throw new NotFoundException("Ticket not found: " + ticket.getId());
        }
    }

    /**
     * True when the caller is a department head (view.department) and the ticket belongs to one of
     * the helpdesk departments linked to their identity department.
     */
    public boolean inHeadedDepartment(Ticket ticket, ErpUserPrincipal principal, User user) {
        if (!principal.has(HelpdeskPermission.TICKET_VIEW_DEPARTMENT) || ticket.getDepartment() == null) {
            return false;
        }
        return homeDepartmentService.headedDepartmentIds(user).contains(ticket.getDepartment().getId());
    }

    /** The helpdesk departments the caller heads; empty without view.department. */
    public Set<Long> headedDepartmentIds(ErpUserPrincipal principal, User user) {
        if (!principal.has(HelpdeskPermission.TICKET_VIEW_DEPARTMENT)) {
            return Set.of();
        }
        return homeDepartmentService.headedDepartmentIds(user);
    }

    /** Same rule as {@link #canView} expressed as a query predicate for list and search endpoints. */
    public Specification<Ticket> visibleTo(ErpUserPrincipal principal, User user) {
        Long userId = user.getId();
        boolean viewAll = principal.has(HelpdeskPermission.TICKET_VIEW_ALL);
        Set<Long> headed = headedDepartmentIds(principal, user);
        return (root, query, cb) -> {
            List<Predicate> any = new ArrayList<>();
            any.add(cb.equal(root.get("requester").get("id"), userId));
            any.add(cb.equal(root.join("creator", JoinType.LEFT).get("id"), userId));
            any.add(cb.equal(root.join("assignee", JoinType.LEFT).get("id"), userId));
            any.add(cb.exists(grantSubquery(root, query, cb, userId)));
            any.add(watchedStandard(root, query, cb, userId));
            if (viewAll) {
                any.add(cb.equal(root.get("confidentiality"), Confidentiality.STANDARD));
            }
            if (!headed.isEmpty()) {
                any.add(cb.and(
                        cb.notEqual(root.get("confidentiality"), Confidentiality.CONFIDENTIAL),
                        root.get("department").get("id").in(headed)));
            }
            return cb.or(any.toArray(new Predicate[0]));
        };
    }

    /** A STANDARD ticket the user watches. */
    private Predicate watchedStandard(Root<Ticket> root, CriteriaQuery<?> query, CriteriaBuilder cb, Long userId) {
        Subquery<Long> sub = query.subquery(Long.class);
        Root<TicketWatcher> watcher = sub.from(TicketWatcher.class);
        sub.select(watcher.<Long>get("userId")).where(
                cb.equal(watcher.get("ticketId"), root.get("id")),
                cb.equal(watcher.get("userId"), userId));
        return cb.and(cb.equal(root.get("confidentiality"), Confidentiality.STANDARD), cb.exists(sub));
    }

    private Subquery<Long> grantSubquery(Root<Ticket> root, CriteriaQuery<?> query, CriteriaBuilder cb, Long userId) {
        Subquery<Long> sub = query.subquery(Long.class);
        Root<TicketAccessGrant> grant = sub.from(TicketAccessGrant.class);
        sub.select(grant.<Long>get("id")).where(
                cb.equal(grant.get("ticket").get("id"), root.get("id")),
                cb.equal(grant.get("user").get("id"), userId),
                cb.or(cb.isNull(grant.get("expiresAt")),
                        cb.greaterThan(grant.<java.time.Instant>get("expiresAt"), java.time.Instant.now())));
        return sub;
    }

    /**
     * Managers and admins may grant access when they can see the ticket themselves, and the owning
     * department's manager may always grant - otherwise an unassigned confidential ticket would be
     * visible to nobody and could never be triaged. Granting is audited; it never reveals the ticket.
     */
    public boolean canGrant(Ticket ticket, ErpUserPrincipal principal, User user) {
        boolean managerial = principal.roles().stream()
                .anyMatch(r -> "MANAGER".equalsIgnoreCase(r) || "ADMIN".equalsIgnoreCase(r));
        if (!managerial) {
            return false;
        }
        User deptManager = ticket.getDepartment().getManager();
        return canView(ticket, principal, user) || (deptManager != null && deptManager.getId().equals(user.getId()));
    }

    /** The ticket's current handler. */
    public boolean isAssignee(Ticket ticket, User user) {
        return ticket.getAssignee() != null && ticket.getAssignee().getId().equals(user.getId());
    }

    public boolean isRequesterOrCreator(Ticket ticket, User user) {
        return ticket.getRequester().getId().equals(user.getId())
                || (ticket.getCreator() != null && ticket.getCreator().getId().equals(user.getId()));
    }
}
