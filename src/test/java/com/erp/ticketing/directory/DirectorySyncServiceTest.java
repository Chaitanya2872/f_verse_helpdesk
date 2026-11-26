package com.erp.ticketing.directory;

import com.erp.ticketing.department.model.Department;
import com.erp.ticketing.department.model.DepartmentMember;
import com.erp.ticketing.department.repository.DepartmentMemberRepository;
import com.erp.ticketing.department.repository.DepartmentRepository;
import com.erp.ticketing.user.model.Role;
import com.erp.ticketing.user.model.User;
import com.erp.ticketing.user.repository.RoleRepository;
import com.erp.ticketing.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DirectorySyncServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final DepartmentRepository departments = mock(DepartmentRepository.class);
    private final DepartmentMemberRepository members = mock(DepartmentMemberRepository.class);
    private final DirectorySyncService service = new DirectorySyncService(users, roles, departments, members);

    private static IdentityDirectoryClient.Account account(String id, String department, String role) {
        return new IdentityDirectoryClient.Account(id, id, id + "@example.test", department, true,
                List.of(role), List.of());
    }

    @Test
    void onlyAdminsBecomeMembersOfTheRosterDepartments() {
        when(roles.findByName("ADMIN")).thenReturn(Optional.of(new Role("ADMIN")));
        when(users.findByErpUserId(any())).thenReturn(Optional.empty());
        long[] ids = {0};
        when(users.save(any())).thenAnswer(call -> {
            User user = call.getArgument(0);
            user.setId(++ids[0]);
            return user;
        });
        when(departments.findAll()).thenReturn(List.of());
        when(departments.save(any())).thenAnswer(call -> call.getArgument(0));

        DirectorySyncService.Result result = service.apply(List.of(
                account("boss", "Human Resources", "ROLE_ADMIN"),
                account("staff", "human resources", "ROLE_EMPLOYEE")));

        assertThat(result).isEqualTo(new DirectorySyncService.Result(2, 1, 1, 1, 0));
        ArgumentCaptor<DepartmentMember> saved = ArgumentCaptor.forClass(DepartmentMember.class);
        verify(members, times(1)).save(saved.capture());
        assertThat(saved.getValue().getUser().getErpUserId()).isEqualTo("boss");
        ArgumentCaptor<Department> department = ArgumentCaptor.forClass(Department.class);
        verify(departments).save(department.capture());
        assertThat(department.getValue().getCode()).isEqualTo("HR");
    }

    @Test
    void aFeedWithoutAdminsChangesNothing() {
        assertThatThrownBy(() -> service.apply(List.of(account("staff", "IT", "ROLE_EMPLOYEE"))))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(users, departments, members);
    }

    @Test
    void departmentCodesStayUnique() {
        Set<String> taken = new HashSet<>(List.of("HR"));
        assertThat(DirectorySyncService.uniqueCode("Hotel Relations", taken)).isEqualTo("HR2");
        assertThat(DirectorySyncService.uniqueCode("Finance", taken)).isEqualTo("FIN");
    }
}
