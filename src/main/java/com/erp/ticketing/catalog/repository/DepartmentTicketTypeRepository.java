package com.erp.ticketing.catalog.repository;

import com.erp.ticketing.catalog.model.DepartmentTicketType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DepartmentTicketTypeRepository extends JpaRepository<DepartmentTicketType, DepartmentTicketType.Key> {

    List<DepartmentTicketType> findByDepartmentIdOrderBySortOrderAscTicketTypeIdAsc(Long departmentId);

    List<DepartmentTicketType> findByTicketTypeId(Long ticketTypeId);

    boolean existsByDepartmentIdAndTicketTypeId(Long departmentId, Long ticketTypeId);
}
