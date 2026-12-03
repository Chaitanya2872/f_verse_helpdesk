-- "Your ticket has been created" email to the ticket's creator and requester, sent alongside the
-- EMAIL_TICKET_CREATED mail to the department's subscribers. Same placeholders as EMAIL_TICKET_CREATED (see V23).
-- Editable under Admin > Notification Templates.

INSERT INTO notification_templates (event_type, subject_template, body_template) VALUES
('EMAIL_TICKET_CREATED_CONFIRMATION',
 'Your ticket has been created: {{ticketNumber}} - {{title}}',
 $tpl$<div style="font-family:Arial,Helvetica,sans-serif;font-size:14px;color:#0f172a;max-width:600px">
<h2 style="font-size:18px;margin:0 0 12px">Your ticket has been created: {{ticketNumber}}</h2>
<p style="margin:0 0 12px">We have received your ticket and the {{department}} team will look into it. You will get another email when it is assigned and when it is resolved.</p>
<table style="border-collapse:collapse;width:100%">
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Ticket</td><td style="padding:6px 0">{{ticketNumber}} - {{title}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Description</td><td style="padding:6px 0">{{description}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Created by</td><td style="padding:6px 0">{{creatorName}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Requested for</td><td style="padding:6px 0">{{requesterName}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Created</td><td style="padding:6px 0">{{createdAt}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Department</td><td style="padding:6px 0">{{department}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Priority</td><td style="padding:6px 0">{{priority}}</td></tr>
<tr><td style="padding:6px 12px 6px 0;color:#64748b;vertical-align:top;white-space:nowrap">Status</td><td style="padding:6px 0">{{status}}</td></tr>
</table>
<p style="margin:16px 0 0"><a href="{{ticketLink}}" style="background:#2563eb;color:#ffffff;padding:8px 14px;border-radius:6px;text-decoration:none">Open ticket</a></p>
</div>$tpl$);
