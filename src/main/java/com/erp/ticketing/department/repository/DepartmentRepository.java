package com.erp.ticketing.department.repository;

import com.erp.ticketing.department.model.Department;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    List<Department> findByActiveTrueOrderByDepartmentNameAsc();

    /** Helpdesk departments linked to an identity department name (department heads' reach). */
    List<Department> findByIdentityDepartmentIgnoreCase(String identityDepartment);

    /** Row-locked read, so two tickets created at once cannot both take the same round-robin turn. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Department d where d.id = :id")
    Optional<Department> findForAssignment(Long id);
}
