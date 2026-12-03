-- Guide sections 6 and 11: "Pending Internal" status, ticket watchers, and links between tickets.

-- ------------------------------------------------------------------ Pending Internal
-- Waiting on another internal team. Unlike WAITING_CUSTOMER it does not pause the SLA unless an SLA policy lists
-- it in pause_statuses ("pause rule explicit").
ALTER TABLE tickets DROP CONSTRAINT tickets_status_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_status_check CHECK (status IN (
    'NEW','TRIAGE','ASSIGNED','IN_PROGRESS','WAITING_CUSTOMER','WAITING_APPROVAL','WAITING_VENDOR','WAITING_INTERNAL',
    'RESOLVED','CLOSED','CANCELLED','REOPENED'));

-- Into the default workflow (the rows with no ticket type), the same way as WAITING_VENDOR. Types with their own
-- workflow keep it unchanged; an admin adds the status there if wanted.
INSERT INTO workflow_transitions (ticket_type_id, from_status, to_status)
SELECT NULL, t.from_status, t.to_status
FROM (VALUES ('IN_PROGRESS', 'WAITING_INTERNAL'),
             ('REOPENED', 'WAITING_INTERNAL'),
             ('WAITING_INTERNAL', 'IN_PROGRESS'),
             ('WAITING_INTERNAL', 'RESOLVED'),
             ('WAITING_INTERNAL', 'CANCELLED')) AS t(from_status, to_status)
WHERE EXISTS (SELECT 1 FROM workflow_transitions WHERE ticket_type_id IS NULL)
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------------ watchers
-- People kept informed about a ticket. A watcher can see a STANDARD ticket and is emailed when it is resolved.
CREATE TABLE ticket_watchers (
    ticket_id  BIGINT NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    user_id    BIGINT NOT NULL REFERENCES users(id),
    added_by   BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (ticket_id, user_id)
);
CREATE INDEX idx_ticket_watchers_user ON ticket_watchers (user_id);

-- ------------------------------------------------------------------ links between tickets
-- Stored in one direction: "ticket_id DUPLICATE_OF related_ticket_id", "ticket_id BLOCKS related_ticket_id".
-- The other ticket shows the inverse ("duplicated by", "blocked by"). RELATES_TO reads the same both ways.
CREATE TABLE ticket_links (
    id                BIGSERIAL PRIMARY KEY,
    ticket_id         BIGINT NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    related_ticket_id BIGINT NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    relation_type     VARCHAR(20) NOT NULL CHECK (relation_type IN ('RELATES_TO', 'DUPLICATE_OF', 'BLOCKS')),
    created_by        BIGINT REFERENCES users(id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (ticket_id <> related_ticket_id),
    UNIQUE (ticket_id, related_ticket_id, relation_type)
);
CREATE INDEX idx_ticket_links_related ON ticket_links (related_ticket_id);
