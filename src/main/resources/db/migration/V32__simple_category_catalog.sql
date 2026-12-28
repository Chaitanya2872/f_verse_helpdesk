-- Simple ticket form: requesters pick only a Category and an optional Subcategory.
--
-- Categories still belong to a ticket type in the data model, so one built-in type, "Helpdesk Request",
-- owns every category offered on the simple form. It is flagged default_catalog and is not shown in the UI.
-- Its owning department is the fallback department for new tickets when no routing rule picks one.

ALTER TABLE ticket_types ADD COLUMN default_catalog BOOLEAN NOT NULL DEFAULT false;
CREATE UNIQUE INDEX uq_ticket_types_default_catalog ON ticket_types (default_catalog) WHERE default_catalog;

DO $$
DECLARE
    r        RECORD;
    v_dept   BIGINT;
    v_type   BIGINT;
    v_parent BIGINT;
BEGIN
    SELECT id INTO v_dept FROM departments WHERE lower(trim(department_name)) = 'general support' ORDER BY id LIMIT 1;
    IF v_dept IS NULL THEN
        SELECT min(id) INTO v_dept FROM departments;
    END IF;

    SELECT id INTO v_type FROM ticket_types WHERE lower(name) = 'helpdesk request';
    IF v_type IS NULL THEN
        INSERT INTO ticket_types (name, description, department_id, lifecycle_status, audience, default_confidentiality,
                                  default_catalog)
        VALUES ('Helpdesk Request', 'Built-in type behind the category-only ticket form', v_dept, 'PUBLISHED', 'ALL',
                'STANDARD', true)
        RETURNING id INTO v_type;
    ELSE
        UPDATE ticket_types SET default_catalog = true, lifecycle_status = 'PUBLISHED',
                                department_id = COALESCE(department_id, v_dept)
        WHERE id = v_type;
    END IF;

    FOR r IN SELECT v.*, (row_number() OVER ())::INT AS ord FROM (VALUES
        ('Furniture',             'Chair'),
        ('Furniture',             'Table / Desk'),
        ('Furniture',             'Cabinet / Storage'),
        ('Furniture',             'Furniture Repair'),
        ('Furniture',             'New Furniture Request'),
        ('Electricity',           'Power Outage'),
        ('Electricity',           'Lights'),
        ('Electricity',           'Switches / Sockets'),
        ('Electricity',           'Fan'),
        ('Electricity',           'UPS / Inverter'),
        ('Electricity',           'Wiring'),
        ('Software Products',     'Installation'),
        ('Software Products',     'License / Activation'),
        ('Software Products',     'Application Error'),
        ('Software Products',     'Login / Access'),
        ('Software Products',     'Update / Upgrade'),
        ('IT Hardware',           'Laptop'),
        ('IT Hardware',           'Desktop'),
        ('IT Hardware',           'Monitor'),
        ('IT Hardware',           'Printer / Scanner'),
        ('IT Hardware',           'Keyboard / Mouse'),
        ('Network & Internet',    'Internet Down'),
        ('Network & Internet',    'Wi-Fi'),
        ('Network & Internet',    'VPN'),
        ('Network & Internet',    'LAN / Cabling'),
        ('Air Conditioning',      'Not Cooling'),
        ('Air Conditioning',      'Noise / Water Leakage'),
        ('Air Conditioning',      'Servicing'),
        ('Plumbing & Water',      'Leakage'),
        ('Plumbing & Water',      'Drinking Water'),
        ('Plumbing & Water',      'Washroom'),
        ('Housekeeping',          'Cleaning'),
        ('Housekeeping',          'Pest Control'),
        ('Housekeeping',          'Waste Disposal'),
        ('Stationery & Supplies', 'Stationery'),
        ('Stationery & Supplies', 'Printer Toner / Cartridge'),
        ('Stationery & Supplies', 'Pantry Supplies'),
        ('Others',                'General Request')
    ) AS v(category, subcategory)
    LOOP
        SELECT id INTO v_parent FROM categories
        WHERE ticket_type_id = v_type AND parent_category_id IS NULL AND lower(name) = lower(r.category);
        IF v_parent IS NULL THEN
            INSERT INTO categories (ticket_type_id, name, active, sort_order)
            VALUES (v_type, r.category, true, r.ord)
            RETURNING id INTO v_parent;
        END IF;

        IF NOT EXISTS (SELECT 1 FROM categories
                       WHERE ticket_type_id = v_type AND parent_category_id = v_parent
                         AND lower(name) = lower(r.subcategory)) THEN
            INSERT INTO categories (ticket_type_id, parent_category_id, name, active, sort_order)
            VALUES (v_type, v_parent, r.subcategory, true, r.ord);
        END IF;
    END LOOP;
END $$;
