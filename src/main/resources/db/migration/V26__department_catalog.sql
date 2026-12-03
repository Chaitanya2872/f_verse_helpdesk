-- Department-wise ticket catalog (Department -> Ticket Type -> Category -> optional Subcategory).
--
-- * department_ticket_types: which departments offer which ticket types. A type can be offered by several
--   departments (the shared "common types"); ticket_types.department_id stays as the type's owning department.
-- * Categories gain a description, an active flag (inactive = kept on old tickets, not offered for new ones) and
--   an order. A subcategory is a category whose parent_category_id points at a top-level category of the same type.
-- * tickets.subcategory_id records the optional subcategory next to category_id.

ALTER TABLE departments ADD COLUMN active BOOLEAN NOT NULL DEFAULT true;

ALTER TABLE categories
    ADD COLUMN description TEXT,
    ADD COLUMN active      BOOLEAN NOT NULL DEFAULT true,
    ADD COLUMN sort_order  INT     NOT NULL DEFAULT 0;

CREATE TABLE department_ticket_types (
    department_id  BIGINT NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
    ticket_type_id BIGINT NOT NULL REFERENCES ticket_types(id) ON DELETE CASCADE,
    sort_order     INT    NOT NULL DEFAULT 0,
    PRIMARY KEY (department_id, ticket_type_id)
);
CREATE INDEX idx_department_ticket_types_type ON department_ticket_types (ticket_type_id);

-- A type with an owning department is offered by that department.
INSERT INTO department_ticket_types (department_id, ticket_type_id)
SELECT department_id, id FROM ticket_types WHERE department_id IS NOT NULL;

-- A type without one could be raised from anywhere (routing picked the department), so every existing
-- department keeps offering it.
INSERT INTO department_ticket_types (department_id, ticket_type_id)
SELECT d.id, t.id FROM departments d CROSS JOIN ticket_types t
WHERE t.department_id IS NULL
ON CONFLICT DO NOTHING;

ALTER TABLE tickets ADD COLUMN subcategory_id BIGINT REFERENCES categories(id);
CREATE INDEX idx_tickets_subcategory ON tickets (subcategory_id);
