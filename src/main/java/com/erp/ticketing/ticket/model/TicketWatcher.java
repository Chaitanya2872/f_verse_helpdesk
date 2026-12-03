package com.erp.ticketing.ticket.model;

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
import java.time.Instant;

/** Someone kept informed about a ticket (guide section 11, ticket_watchers). */
@Entity
@Table(name = "ticket_watchers")
@IdClass(TicketWatcher.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class TicketWatcher {

    @Id
    @Column(name = "ticket_id")
    private Long ticketId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "added_by")
    private Long addedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public TicketWatcher(Long ticketId, Long userId, Long addedBy) {
        this.ticketId = ticketId;
        this.userId = userId;
        this.addedBy = addedBy;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long ticketId;
        private Long userId;
    }
}
