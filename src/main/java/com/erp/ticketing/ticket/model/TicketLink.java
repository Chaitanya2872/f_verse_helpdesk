package com.erp.ticketing.ticket.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * A link between two tickets, stored in one direction: "ticket DUPLICATE_OF related", "ticket BLOCKS related".
 * The related ticket shows the inverse. RELATES_TO reads the same both ways.
 */
@Entity
@Table(name = "ticket_links")
@Getter
@Setter
public class TicketLink {

    public enum Type { RELATES_TO, DUPLICATE_OF, BLOCKS }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_id", nullable = false)
    private Long ticketId;

    @Column(name = "related_ticket_id", nullable = false)
    private Long relatedTicketId;

    @Enumerated(EnumType.STRING)
    @Column(name = "relation_type", nullable = false, length = 20)
    private Type relationType;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
