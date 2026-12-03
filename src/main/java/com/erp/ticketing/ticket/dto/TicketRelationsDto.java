package com.erp.ticketing.ticket.dto;

import java.time.Instant;

/** Watchers of a ticket and links between tickets. */
public final class TicketRelationsDto {

    private TicketRelationsDto() {
    }

    /** {@code self} is true for the caller's own entry. */
    public record Watcher(Long userId, String name, boolean self, Instant createdAt) {
    }

    /** Omit userId to watch the ticket yourself. */
    public record WatchRequest(Long userId) {
    }

    /**
     * One link as seen from the ticket being viewed. {@code relation} is RELATES_TO, DUPLICATE_OF, DUPLICATED_BY,
     * BLOCKS or BLOCKED_BY.
     */
    public record Link(Long id, String relation, Long ticketId, String ticketNumber, String title, String status,
                       Instant createdAt) {
    }

    /**
     * {@code relation}: RELATES_TO, DUPLICATE_OF, DUPLICATED_BY, BLOCKS or BLOCKED_BY, from this ticket's point of view.
     * The other ticket is given by id or by its number (e.g. SW-2026-000012).
     */
    public record LinkRequest(String relation, Long relatedTicketId, String relatedTicketNumber) {
    }
}
