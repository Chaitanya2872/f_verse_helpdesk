package com.erp.ticketing.assignment;

import com.erp.ticketing.integration.notification.event.TicketUnassignedEvent;
import com.erp.ticketing.sla.job.SlaMonitoringJob;
import com.erp.ticketing.ticket.model.Ticket;
import com.erp.ticketing.ticket.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

import static net.logstash.logback.argument.StructuredArguments.kv;

/**
 * Guide section 8, "unassigned aging": once a ticket has waited unassigned longer than its department's
 * {@code unassignedAlertMinutes}, its leads and manager are emailed (through the notification outbox). Each ticket
 * is alerted at most once; departments without the setting are never alerted.
 *
 * <p>The ticket is stamped and the event recorded in the same transaction, so a crash cannot send the alert
 * without remembering it, or remember it without sending.
 */
@Component
public class UnassignedTicketAlertJob {

    private static final Logger log = LoggerFactory.getLogger(UnassignedTicketAlertJob.class);

    private final TicketRepository tickets;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public UnassignedTicketAlertJob(TicketRepository tickets, ApplicationEventPublisher events,
                                    PlatformTransactionManager transactionManager) {
        this.tickets = tickets;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @org.springframework.beans.factory.annotation.Value("${app.assignment.unassigned-alert.enabled:true}")
    private boolean enabled = true;

    @Scheduled(fixedDelayString = "${app.assignment.unassigned-alert.fixed-delay-ms:60000}")
    public void scheduledTick() {
        if (!enabled) {
            return;
        }
        try {
            scan(Instant.now());
        } catch (RuntimeException ex) {
            log.error("Unassigned-ticket alert scan failed", ex);
        }
    }

    /** @return how many tickets were alerted about */
    public int scan(Instant now) {
        Integer alerted = tx.execute(status -> {
            int count = 0;
            for (Ticket ticket : tickets.findUnassignedAlertCandidates(SlaMonitoringJob.TERMINAL_STATUSES)) {
                Integer minutes = ticket.getDepartment().getUnassignedAlertMinutes();
                if (minutes == null || ticket.getCreatedAt() == null
                        || now.isBefore(ticket.getCreatedAt().plus(Duration.ofMinutes(minutes)))) {
                    continue;
                }
                ticket.setUnassignedAlertSentAt(now);
                tickets.save(ticket);
                events.publishEvent(new TicketUnassignedEvent(ticket.getId()));
                log.info("Ticket still unassigned; alerted the department", kv("ticketId", ticket.getId()),
                        kv("departmentId", ticket.getDepartment().getId()), kv("minutes", minutes));
                count++;
            }
            return count;
        });
        return alerted == null ? 0 : alerted;
    }
}
