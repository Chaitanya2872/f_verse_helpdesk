package com.erp.ticketing.reporting.dto;

/**
 * Open (non-terminal) tickets by age since creation, in the guide's bands (section 14): 0-1, 2-3, 4-7, 8-14 and 15+
 * days. {@code band} is the label, e.g. "0-1"; {@code minDays}/{@code maxDays} bound it (maxDays null = no upper bound).
 */
public record TicketAgingResponse(String band, int minDays, Integer maxDays, long count) {
}
