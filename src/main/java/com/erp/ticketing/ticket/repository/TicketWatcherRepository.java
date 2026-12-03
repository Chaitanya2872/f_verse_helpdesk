package com.erp.ticketing.ticket.repository;

import com.erp.ticketing.ticket.model.TicketWatcher;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TicketWatcherRepository extends JpaRepository<TicketWatcher, TicketWatcher.Key> {

    List<TicketWatcher> findByTicketIdOrderByCreatedAtAsc(Long ticketId);

    Optional<TicketWatcher> findByTicketIdAndUserId(Long ticketId, Long userId);

    boolean existsByTicketIdAndUserId(Long ticketId, Long userId);
}
