-- The date the requester would like the ticket done by (guide section 5). Informational only: it does not change
-- the SLA due dates, which come from the SLA policy.
ALTER TABLE tickets ADD COLUMN preferred_due_date DATE;
