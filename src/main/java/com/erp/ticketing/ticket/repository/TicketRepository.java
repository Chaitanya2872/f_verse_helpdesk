package com.erp.ticketing.ticket.repository;

import com.erp.ticketing.ticket.model.Ticket;
import com.erp.ticketing.ticket.model.TicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

    List<Ticket> findByStatusNotInAndResolutionDueIsNotNull(Collection<TicketStatus> statuses);

    Optional<Ticket> findByTicketNumberIgnoreCase(String ticketNumber);

    /** [assigneeId, open ticket count] for those of {@code assigneeIds} with at least one open ticket. */
    @Query("select t.assignee.id, count(t) from Ticket t where t.assignee.id in :assigneeIds "
            + "and t.status not in :terminal group by t.assignee.id")
    List<Object[]> countOpenByAssignee(Collection<Long> assigneeIds, Collection<TicketStatus> terminal);

    /** Open, unassigned tickets not yet alerted about, in departments that have an unassigned-ticket alert. */
    @Query("select t from Ticket t join fetch t.department d where t.assignee is null and t.unassignedAlertSentAt is null "
            + "and d.unassignedAlertMinutes is not null and t.status not in :terminal")
    List<Ticket> findUnassignedAlertCandidates(Collection<TicketStatus> terminal);
}
