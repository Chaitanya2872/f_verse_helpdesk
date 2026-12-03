package com.erp.ticketing.integration.notification;

/**
 * The ticket lifecycle events that raise notifications through the notification-service.
 * {@link #TICKET_REMINDER} is WhatsApp-only: it is raised by the SLA reminder job, not by a ticket change.
 * {@link #TICKET_CREATED_CONFIRMATION} is email-only: the "your ticket was created" mail to the ticket's creator and
 * requester, sent alongside the {@link #TICKET_CREATED} mail to the department's subscribers.
 */
public enum NotificationEventType {
    TICKET_CREATED,
    TICKET_CREATED_CONFIRMATION,
    TICKET_ASSIGNED,
    TICKET_RESOLVED,
    TICKET_REMINDER,
    /** Email-only: a ticket still unassigned past its department's alert time, to the department's leads and manager. */
    TICKET_UNASSIGNED
}
