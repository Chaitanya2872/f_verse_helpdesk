package com.erp.ticketing.ticket.model;

/**
 * Baseline lifecycle (BRS 6.3). NEW is the "Submitted" state; WAITING_CUSTOMER
 * is "Waiting for Requester", WAITING_VENDOR is "Waiting for Third Party" and
 * WAITING_INTERNAL is "Pending Internal" (another team), which pauses the SLA only
 * where an SLA policy says so.
 */
public enum TicketStatus {
    NEW, TRIAGE, ASSIGNED, IN_PROGRESS, WAITING_CUSTOMER, WAITING_APPROVAL, WAITING_VENDOR, WAITING_INTERNAL,
    RESOLVED, CLOSED, CANCELLED, REOPENED
}
