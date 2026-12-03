package com.erp.ticketing.department.service;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.integration.notification.whatsapp.IdentityPhoneDirectory;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which helpdesk departments a department head heads.
 *
 * <p>A person's department is their identity-service department (users.department, copied from
 * Fawnix emp_department). It is cached on the helpdesk user and refreshed from identity every
 * {@link #REFRESH_AFTER}; when identity cannot be reached the cached value is kept and the lookup is
 * retried after {@link #RETRY_AFTER}. A head's departments are the helpdesk departments an admin
 * linked to that name in Ticket Settings (Department.identityDepartment), matched ignoring case.
 */
@Service
public class HomeDepartmentService {

    static final Duration REFRESH_AFTER = Duration.ofMinutes(30);
    static final Duration RETRY_AFTER = Duration.ofMinutes(2);

    private final IdentityPhoneDirectory identity;
    private final UserRepository users;
    private final DepartmentRepository departments;
    private final TransactionTemplate newTransaction;

    public HomeDepartmentService(IdentityPhoneDirectory identity, UserRepository users,
                                 DepartmentRepository departments, PlatformTransactionManager transactionManager) {
        this.identity = identity;
        this.users = users;
        this.departments = departments;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The person's identity department, refreshed from identity-service when stale; null when they have none. */
    public String homeDepartment(User user) {
        Instant now = Instant.now();
        Instant checked = user.getHomeDepartmentCheckedAt();
        if (checked != null && checked.plus(REFRESH_AFTER).isAfter(now)) {
            return user.getHomeDepartment();
        }
        IdentityPhoneDirectory.ProfileLookup profile = identity.profile(user.getErpUserId());
        String department = user.getHomeDepartment();
        Instant nextChecked;
        IdentityPhoneDirectory.Status status = profile == null || profile.status() == null
                ? IdentityPhoneDirectory.Status.UNAVAILABLE : profile.status();
        switch (status) {
            case FOUND -> {
                department = profile.department();
                nextChecked = now;
            }
            case NOT_FOUND -> {
                department = null;
                nextChecked = now;
            }
            // Unreachable or misconfigured: keep what we had and try again soon.
            default -> nextChecked = now.minus(REFRESH_AFTER).plus(RETRY_AFTER);
        }
        store(user, department, nextChecked);
        return department;
    }

    /** Ids of the helpdesk departments linked to the person's identity department; empty when none. */
    public Set<Long> headedDepartmentIds(User user) {
        return headedDepartments(user).stream().map(Department::getId).collect(Collectors.toSet());
    }

    public List<Department> headedDepartments(User user) {
        String home = homeDepartment(user);
        if (home == null || home.isBlank()) {
            return List.of();
        }
        return departments.findByIdentityDepartmentIgnoreCase(home.trim());
    }

    private void store(User user, String department, Instant checkedAt) {
        boolean changed = !Objects.equals(department, user.getHomeDepartment());
        user.setHomeDepartment(department);
        user.setHomeDepartmentCheckedAt(checkedAt);
        if (user.getId() == null) {
            return;
        }
        Long id = user.getId();
        newTransaction.executeWithoutResult(status -> users.findById(id).ifPresent(row -> {
            if (changed || !Objects.equals(row.getHomeDepartmentCheckedAt(), checkedAt)) {
                row.setHomeDepartment(department);
                row.setHomeDepartmentCheckedAt(checkedAt);
                users.save(row);
            }
        }));
    }
}
