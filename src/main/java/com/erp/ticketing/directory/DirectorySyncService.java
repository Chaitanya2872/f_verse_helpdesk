package com.erp.ticketing.directory;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.model.DepartmentMember;
import com.erp.ticketing.department.repository.DepartmentMemberRepository;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.user.model.Role;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.RoleRepository;
import com.erp.ticketing.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mirrors identity-service's accounts into helpdesk. Departments are created from the roster's
 * department names, and admins - the only people who handle tickets - are made the members of
 * every department, which is what the handler pickers and new-ticket notifications read.
 */
@Service
public class DirectorySyncService {

    static final String ADMIN_ROLE = "ADMIN";
    private static final String ADMIN_PERMISSION = "feature.helpdesk.admin";
    private static final Set<String> PLATFORM_ADMIN_ROLES =
            Set.of("ROLE_ADMIN", "ROLE_PLATFORM_SUPER_ADMIN", "ROLE_MASTER");

    public record Result(int users, int admins, int departmentsCreated, int membershipsAdded,
                         int membershipsRemoved) {
    }

    private final UserRepository users;
    private final RoleRepository roles;
    private final DepartmentRepository departments;
    private final DepartmentMemberRepository members;

    public DirectorySyncService(UserRepository users, RoleRepository roles, DepartmentRepository departments,
                                DepartmentMemberRepository members) {
        this.users = users;
        this.roles = roles;
        this.departments = departments;
        this.members = members;
    }

    @Transactional
    public Result apply(List<IdentityDirectoryClient.Account> accounts) {
        // An empty or admin-less feed is far likelier a fault than the truth; acting on it would
        // leave nobody to handle tickets.
        if (accounts == null || accounts.stream().noneMatch(a -> a.active() && isAdmin(a))) {
            throw new IllegalStateException("Directory feed has no active admin - nothing was changed");
        }
        Role adminRole = roles.findByName(ADMIN_ROLE).orElseGet(() -> roles.save(new Role(ADMIN_ROLE)));

        List<User> admins = new ArrayList<>();
        int synced = 0;
        for (IdentityDirectoryClient.Account account : accounts) {
            User user = users.findByErpUserId(account.id()).orElse(null);
            if (user == null) {
                if (!account.active()) {
                    continue;
                }
                user = new User();
                user.setErpUserId(account.id());
            }
            user.setName(account.name());
            user.setEmail(account.email());
            user.setActive(account.active());
            // The identity department decides department heads' reach (HomeDepartmentService).
            String home = account.department() == null || account.department().isBlank() ? null : account.department().trim();
            user.setHomeDepartment(home);
            user.setHomeDepartmentCheckedAt(java.time.Instant.now());
            boolean admin = account.active() && isAdmin(account);
            if (admin) {
                user.getRoles().add(adminRole);
            } else {
                user.getRoles().removeIf(r -> ADMIN_ROLE.equals(r.getName()));
            }
            user = users.save(user);
            synced++;
            if (admin) {
                admins.add(user);
            }
        }

        List<Department> all = new ArrayList<>(departments.findAll());
        int created = createMissingDepartments(accounts, all);

        Set<Long> adminIds = new HashSet<>();
        admins.forEach(a -> adminIds.add(a.getId()));
        int added = 0;
        int removed = 0;
        for (Department department : all) {
            Set<Long> present = new HashSet<>();
            for (DepartmentMember member : members.findByDepartment_Id(department.getId())) {
                if (adminIds.contains(member.getUser().getId())) {
                    present.add(member.getUser().getId());
                } else {
                    members.delete(member);
                    removed++;
                }
            }
            for (User admin : admins) {
                if (!present.contains(admin.getId())) {
                    DepartmentMember member = new DepartmentMember();
                    member.setDepartment(department);
                    member.setUser(admin);
                    members.save(member);
                    added++;
                }
            }
        }
        return new Result(synced, admins.size(), created, added, removed);
    }

    /** Names are matched ignoring case; existing departments are never renamed or deleted. */
    private int createMissingDepartments(List<IdentityDirectoryClient.Account> accounts, List<Department> all) {
        Set<String> names = new HashSet<>();
        Set<String> codes = new HashSet<>();
        all.forEach(d -> {
            names.add(d.getDepartmentName().trim().toLowerCase(Locale.ROOT));
            codes.add(d.getCode());
        });
        // An existing department with the same name as an identity department, not yet linked, is linked to it.
        for (Department department : all) {
            if (department.getIdentityDepartment() == null) {
                String own = department.getDepartmentName().trim();
                boolean known = accounts.stream().anyMatch(a -> a.department() != null
                        && a.department().trim().equalsIgnoreCase(own));
                if (known) {
                    department.setIdentityDepartment(own);
                    departments.save(department);
                }
            }
        }
        int created = 0;
        for (IdentityDirectoryClient.Account account : accounts) {
            String name = account.department() == null ? "" : account.department().trim();
            if (!account.active() || name.isEmpty() || !names.add(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Department department = new Department();
            department.setDepartmentName(name);
            department.setCode(uniqueCode(name, codes));
            department.setIdentityDepartment(name);
            all.add(departments.save(department));
            created++;
        }
        return created;
    }

    /** The code prefixes ticket numbers, so two departments must not share one. */
    static String uniqueCode(String name, Set<String> taken) {
        StringBuilder initials = new StringBuilder();
        for (String word : name.split("[^A-Za-z0-9]+")) {
            if (!word.isEmpty()) {
                initials.append(word.charAt(0));
            }
        }
        boolean useInitials = initials.length() >= 2;
        String source = useInitials ? initials.toString() : name.replaceAll("[^A-Za-z0-9]", "");
        String base = source.isEmpty()
                ? "HD"
                : source.substring(0, Math.min(useInitials ? 5 : 3, source.length())).toUpperCase(Locale.ROOT);
        String code = base;
        for (int n = 2; !taken.add(code); n++) {
            code = base + n;
        }
        return code;
    }

    private static boolean isAdmin(IdentityDirectoryClient.Account account) {
        return (account.roles() != null && account.roles().stream().anyMatch(PLATFORM_ADMIN_ROLES::contains))
                || (account.permissions() != null && account.permissions().contains(ADMIN_PERMISSION));
    }
}
