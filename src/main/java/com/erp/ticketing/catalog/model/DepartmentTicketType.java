package com.erp.ticketing.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * A department offers a ticket type. A type may be offered by several departments (the shared "common types");
 * the order is the department's own.
 */
@Entity
@Table(name = "department_ticket_types")
@IdClass(DepartmentTicketType.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class DepartmentTicketType {

    @Id
    @Column(name = "department_id")
    private Long departmentId;

    @Id
    @Column(name = "ticket_type_id")
    private Long ticketTypeId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public DepartmentTicketType(Long departmentId, Long ticketTypeId, int sortOrder) {
        this.departmentId = departmentId;
        this.ticketTypeId = ticketTypeId;
        this.sortOrder = sortOrder;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long departmentId;
        private Long ticketTypeId;

        public Key(Long departmentId, Long ticketTypeId) {
            this.departmentId = departmentId;
            this.ticketTypeId = ticketTypeId;
        }
    }
}
