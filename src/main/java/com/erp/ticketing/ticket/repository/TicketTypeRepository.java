package com.erp.ticketing.ticket.repository;

import com.erp.ticketing.ticket.model.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    /** The built-in type behind the category-only ticket form (V32). */
    Optional<TicketType> findFirstByDefaultCatalogTrue();
}
