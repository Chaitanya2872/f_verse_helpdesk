-- Assignment (guide section 8).
--
-- * assignment_mode: how a new ticket that routing left unassigned gets a handler.
--   MANUAL (default, the previous behaviour): it waits in the department queue.
--   ROUND_ROBIN: the next member after the one who got the last automatic ticket.
--   LEAST_LOADED: the member with the fewest open tickets (ties go round-robin).
-- * last_auto_assignee_id: where round-robin continues from.
-- * unassigned_alert_minutes: when set, the department's leads and manager are emailed once about a ticket still
--   unassigned this long after creation. tickets.unassigned_alert_sent_at records that the alert went out.

ALTER TABLE departments
    ADD COLUMN assignment_mode VARCHAR(20) NOT NULL DEFAULT 'MANUAL'
        CHECK (assignment_mode IN ('MANUAL', 'ROUND_ROBIN', 'LEAST_LOADED')),
    ADD COLUMN last_auto_assignee_id BIGINT REFERENCES users(id),
    ADD COLUMN unassigned_alert_minutes INT CHECK (unassigned_alert_minutes > 0);

ALTER TABLE tickets ADD COLUMN unassigned_alert_sent_at TIMESTAMPTZ;
CREATE INDEX idx_tickets_unassigned_open ON tickets (department_id, created_at)
    WHERE assignee_id IS NULL AND unassigned_alert_sent_at IS NULL;

INSERT INTO notification_templates (event_type, subject_template, body_template) VALUES
('EMAIL_TICKET_UNASSIGNED',
 'Still unassigned: {{ticketNumber}} - {{title}}',
 $tpl$<div style="font-family:Arial,Helvetica,sans-serif;font-size:14px;color:#0f172a;max-width:600px">
<h2 style="font-size:18px;margin:0 0 12px">Still unassigned: {{ticketNumber}}</h2>
<p style="margin:0 0 12px">This {{department}} ticket has no handler yet. Please assign it.</p>
<table style="border-collapse:collapse;width:100%">
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Ticket</td><td style="padding:6px 0">{{ticketNumber}} - {{title}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Requested by</td><td style="padding:6px 0">{{requesterName}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Created</td><td style="padding:6px 0">{{createdAt}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Priority</td><td style="padding:6px 0">{{priority}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">First response due</td><td style="padding:6px 0">{{firstResponseDue}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Resolution due</td><td style="padding:6px 0">{{resolutionDue}}</td></tr>
</table>
<p style="margin:16px 0 0"><a href="{{ticketLink}}" style="background:#2563eb;color:#ffffff;padding:8px 14px;border-radius:6px;text-decoration:none">Open ticket</a></p>
</div>$tpl$);
