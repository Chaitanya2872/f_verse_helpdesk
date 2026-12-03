package com.erp.ticketing.integration.notification.event;

import com.erp.ticketing.integration.notification.NotificationEventType;

/** A ticket has waited unassigned past its department's alert time. Raised once per ticket. */
public record TicketUnassignedEvent(Long ticketId) implements TicketNotificationEvent {

    @Override
    public NotificationEventType type() {
        return NotificationEventType.TICKET_UNASSIGNED;
    }

    @Override
    public String dedupeKey() {
        return "TICKET_UNASSIGNED:" + ticketId;
    }
}
