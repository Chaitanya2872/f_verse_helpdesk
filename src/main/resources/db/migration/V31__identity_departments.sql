-- Department heads (identity-service V52, feature.helpdesk.ticket.view.department) see the tickets of
-- their department. "Their department" is the employee's identity department - users.department in
-- identity-service, copied from Fawnix emp_department - which is free text, so each helpdesk
-- department records the identity department name it stands for.

-- The identity department name this helpdesk department serves; matched ignoring case. Null = not linked.
ALTER TABLE departments ADD COLUMN identity_department VARCHAR(160);

-- The person's identity department, cached from identity-service, and when it was last fetched.
ALTER TABLE users ADD COLUMN home_department VARCHAR(160);
ALTER TABLE users ADD COLUMN home_department_checked_at TIMESTAMPTZ;

CREATE INDEX idx_departments_identity_department ON departments (lower(identity_department));
