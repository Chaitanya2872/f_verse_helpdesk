package com.erp.ticketing.user.controller;

import com.erp.ticketing.department.service.HomeDepartmentService;
import com.erp.ticketing.integration.notification.whatsapp.IdentityPhoneDirectory;
import com.erp.ticketing.security.ErpUserPrincipal;
import com.erp.ticketing.security.HelpdeskPermission;
import com.erp.ticketing.user.dto.CurrentUserResponse;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.service.UserService;
import com.erp.ticketing.user.dto.UserSummaryResponse;
import com.erp.ticketing.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.TreeSet;

@RestController
@RequestMapping("/api/helpdesk")
public class UserController {

    private final UserService userService;
    private final UserRepository userRepository;
    private final HomeDepartmentService homeDepartmentService;
    private final IdentityPhoneDirectory identityDirectory;

    public UserController(UserService userService, UserRepository userRepository,
                          HomeDepartmentService homeDepartmentService, IdentityPhoneDirectory identityDirectory) {
        this.userService = userService;
        this.userRepository = userRepository;
        this.homeDepartmentService = homeDepartmentService;
        this.identityDirectory = identityDirectory;
    }

    /**
     * People who have used the helpdesk (accounts are created on first contact), for user pickers.
     * Needs at least two characters so the directory cannot be dumped; emails only for people who assign.
     */
    @GetMapping("/users")
    public List<UserSummaryResponse> search(@RequestParam String q,
                                            @AuthenticationPrincipal ErpUserPrincipal principal) {
        String needle = q == null ? "" : q.trim();
        if (needle.length() < 2) {
            return List.of();
        }
        boolean staff = principal.hasAny(HelpdeskPermission.TICKET_ASSIGN, HelpdeskPermission.TICKET_REASSIGN,
                HelpdeskPermission.TICKET_ASSIGN_DEPARTMENT, HelpdeskPermission.TICKET_VIEW_ALL)
                || principal.roles().stream().anyMatch(r ->
                "AGENT".equalsIgnoreCase(r) || "MANAGER".equalsIgnoreCase(r) || "ADMIN".equalsIgnoreCase(r));
        return userRepository.search(needle, PageRequest.of(0, 10)).stream()
                .map(u -> new UserSummaryResponse(u.getId(), u.getName(), staff ? u.getEmail() : null))
                .toList();
    }

    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal ErpUserPrincipal principal) {
        // Ensure the users table reflects the latest identity headers on every call,
        // and capture the resolved row so callers get the internal numeric id too -
        // needed by the frontend to build "my tickets" filters against
        // TicketResponse.assigneeId/requesterId, which are this internal id, not erpUserId.
        User currentUser = userService.getOrCreateCurrentUser(principal);
        boolean head = principal.has(HelpdeskPermission.TICKET_VIEW_DEPARTMENT);
        String homeDepartment = homeDepartmentService.homeDepartment(currentUser);
        List<CurrentUserResponse.DepartmentRef> headed = head
                ? homeDepartmentService.headedDepartments(currentUser).stream()
                        .map(d -> new CurrentUserResponse.DepartmentRef(d.getId(), d.getDepartmentName()))
                        .toList()
                : List.of();
        return new CurrentUserResponse(currentUser.getId(), principal.erpUserId(), principal.email(), principal.name(),
                principal.roles(), new TreeSet<>(principal.permissions()), homeDepartment, headed);
    }

    /** Identity's department names (from Fawnix), for linking a helpdesk department in Ticket Settings. */
    @GetMapping("/admin/identity-departments")
    public List<String> identityDepartments() {
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<String> fromIdentity = identityDirectory.identityDepartments();
        if (fromIdentity != null) {
            names.addAll(fromIdentity);
        }
        return List.copyOf(names);
    }
}
