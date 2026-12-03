package com.erp.ticketing.ticket.repository;

import com.erp.ticketing.ticket.model.TicketLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TicketLinkRepository extends JpaRepository<TicketLink, Long> {

    /** Links in either direction. */
    @Query("select l from TicketLink l where l.ticketId = :ticketId or l.relatedTicketId = :ticketId order by l.createdAt")
    List<TicketLink> findInvolving(Long ticketId);

    boolean existsByTicketIdAndRelatedTicketIdAndRelationType(Long ticketId, Long relatedTicketId, TicketLink.Type type);
}
