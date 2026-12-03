-- Starter catalog from the "Department-wise Ticket Management" implementation guide (sections 3 and 4):
-- 9 departments, their ticket types and categories, and the shared common types.
--
-- Safe to run against a database that already has data:
-- * a department is matched by name (case-insensitive, as the identity directory sync does), so a department
--   synced from identity with the same name is reused, not duplicated;
-- * a ticket type is matched by name (names are unique), so existing types such as "Incident" and
--   "Change Request" are reused and only gain the missing categories;
-- * a category is matched by type + name among top-level categories.
-- Everything is created active/published. Admins deactivate what a department does not handle.
-- Employee Relations and Payroll Support default to RESTRICTED confidentiality (guide section 9 / 15).

DO $$
DECLARE
    d   RECORD;
    r   RECORD;
    v_dept BIGINT;
    v_type BIGINT;
    v_code VARCHAR(10);
BEGIN
    -- ------------------------------------------------------------------ departments
    FOR d IN SELECT * FROM (VALUES
        ('Software',                    'SW',    'Bugs, development requests, technical support, deployments and maintenance'),
        ('Sales',                       'SALES', 'Leads, customers, quotations, orders and sales support'),
        ('CRM',                         'CRM',   'CRM access, data, configuration, automation and integrations'),
        ('P2P',                         'P2P',   'Purchase requests, vendors, purchase orders, invoices and payments'),
        ('Presales',                    'PRE',   'Demos, proposals, solution design, requirement analysis and POCs'),
        ('Finance & Accounts',          'FIN',   'Expenses, payables, receivables, payroll, accounting and taxation'),
        ('HR',                          'HR',    'Employee information, attendance, leave, documents and HR support'),
        ('IT / Infrastructure',         'IT',    'Hardware, software, access, network and security'),
        ('Administration / Facilities', 'ADMIN', 'Facilities, office services and assets')
    ) AS t(name, code, description)
    LOOP
        IF NOT EXISTS (SELECT 1 FROM departments WHERE lower(trim(department_name)) = lower(d.name)) THEN
            v_code := d.code;
            IF EXISTS (SELECT 1 FROM departments WHERE code = v_code) THEN
                v_code := left(d.code, 4) || '2';
            END IF;
            INSERT INTO departments (department_name, code, description, active) VALUES (d.name, v_code, d.description, true);
        END IF;
    END LOOP;

    -- ------------------------------------------------------------------ types and categories
    FOR r IN SELECT v.*, (row_number() OVER ())::INT AS ord FROM (VALUES
        -- Software
        ('Software', 'Bug / Defect', 'UI Bug', 'Layout/control/rendering problem'),
        ('Software', 'Bug / Defect', 'API / Backend Bug', 'Unexpected API/server behavior'),
        ('Software', 'Bug / Defect', 'Database Issue', 'Query, data, schema, persistence defect'),
        ('Software', 'Bug / Defect', 'Authentication / Login Bug', 'Login/token/session defect'),
        ('Software', 'Bug / Defect', 'Performance Issue', 'Slow response or timeout'),
        ('Software', 'Bug / Defect', 'Production Bug', 'Live system defect'),
        ('Software', 'Bug / Defect', 'Integration Bug', 'Cross-system defect'),
        ('Software', 'Development Request', 'New Feature', 'New capability'),
        ('Software', 'Development Request', 'Feature Enhancement', 'Improve existing feature'),
        ('Software', 'Development Request', 'Change Request', 'Change behavior/requirement'),
        ('Software', 'Development Request', 'Workflow Modification', 'Change process flow'),
        ('Software', 'Development Request', 'UI / UX Improvement', 'Usability refinement'),
        ('Software', 'Technical Support', 'API Support', 'API usage/troubleshooting'),
        ('Software', 'Technical Support', 'Database Support', 'Database troubleshooting'),
        ('Software', 'Technical Support', 'Configuration Issue', 'Environment/configuration'),
        ('Software', 'Technical Support', 'Technical Investigation', 'Root cause/feasibility'),
        ('Software', 'Deployment', 'Production Deployment', 'Production release'),
        ('Software', 'Deployment', 'Staging Deployment', 'Staging release'),
        ('Software', 'Deployment', 'Rollback Request', 'Revert release'),
        ('Software', 'Deployment', 'Release Management', 'Release coordination'),
        ('Software', 'Maintenance', 'Code Refactoring', 'Maintainability improvement'),
        ('Software', 'Maintenance', 'Security Updates', 'Security patches'),
        ('Software', 'Maintenance', 'Dependency Updates', 'Library/runtime updates'),
        -- Sales
        ('Sales', 'Lead Management', 'New Lead', 'Capture prospect'),
        ('Sales', 'Lead Management', 'Lead Assignment', 'Assign/reassign lead'),
        ('Sales', 'Lead Management', 'Lead Follow-up', 'Follow-up support'),
        ('Sales', 'Lead Management', 'Lead Conversion', 'Convert prospect'),
        ('Sales', 'Lead Management', 'Lead Data Correction', 'Correct lead details'),
        ('Sales', 'Customer Management', 'New Customer', 'Customer record/onboarding'),
        ('Sales', 'Customer Management', 'Customer Update', 'Update profile'),
        ('Sales', 'Customer Management', 'Customer Information Request', 'Customer information help'),
        ('Sales', 'Sales Support', 'Product Information', 'Product details'),
        ('Sales', 'Sales Support', 'Demo Request', 'Product demo'),
        ('Sales', 'Sales Support', 'Pricing Request', 'Pricing information'),
        ('Sales', 'Sales Support', 'Proposal Request', 'Proposal support'),
        ('Sales', 'Sales Support', 'Sales Assistance', 'General sales support'),
        ('Sales', 'Quotation', 'New Quotation', 'Prepare quotation'),
        ('Sales', 'Quotation', 'Quotation Revision', 'Revise quote'),
        ('Sales', 'Quotation', 'Discount Approval', 'Discount authorization'),
        ('Sales', 'Quotation', 'Pricing Approval', 'Pricing authorization'),
        ('Sales', 'Order Management', 'New Sales Order', 'Create order'),
        ('Sales', 'Order Management', 'Order Modification', 'Modify order'),
        ('Sales', 'Order Management', 'Order Cancellation', 'Cancel order'),
        ('Sales', 'Sales Operations', 'Sales Report', 'Sales reporting'),
        ('Sales', 'Sales Operations', 'Target / Achievement Update', 'Targets/achievement data'),
        -- CRM
        ('CRM', 'CRM Support', 'CRM Access Issue', 'Login/access issue'),
        ('CRM', 'CRM Support', 'CRM Error', 'Application error'),
        ('CRM', 'CRM Support', 'CRM Performance Issue', 'Slow CRM'),
        ('CRM', 'CRM Support', 'Module Issue', 'Module problem'),
        ('CRM', 'Customer Data', 'Customer Data Correction', 'Update record'),
        ('CRM', 'Customer Data', 'Duplicate Customer', 'Resolve duplicate'),
        ('CRM', 'Customer Data', 'Data Import', 'Import records'),
        ('CRM', 'Customer Data', 'Data Export', 'Export records'),
        ('CRM', 'Customer Data', 'Data Migration', 'Migration activity'),
        ('CRM', 'Configuration', 'Field Configuration', 'Configure fields'),
        ('CRM', 'Configuration', 'Form Configuration', 'Form layout/validation'),
        ('CRM', 'Configuration', 'Workflow Configuration', 'Workflow rules'),
        ('CRM', 'Configuration', 'Role / Permission Configuration', 'Permissions'),
        ('CRM', 'Configuration', 'Master Data Configuration', 'Master data'),
        ('CRM', 'Automation', 'Automation Failure', 'Automation error'),
        ('CRM', 'Automation', 'Workflow Failure', 'Workflow failure'),
        ('CRM', 'Automation', 'Notification Failure', 'Notification issue'),
        ('CRM', 'Integration', 'API Integration Issue', 'API issue'),
        ('CRM', 'Integration', 'Third-Party Integration', 'External integration'),
        ('CRM', 'Integration', 'Sync Failure', 'Sync issue'),
        ('CRM', 'Enhancement', 'CRM Feature Request', 'New CRM capability'),
        ('CRM', 'Enhancement', 'Customization Request', 'Customization'),
        ('CRM', 'Enhancement', 'Report Modification', 'Report change'),
        -- P2P
        ('P2P', 'Purchase Request', 'New Purchase Request', 'Request goods/services'),
        ('P2P', 'Purchase Request', 'Purchase Request Modification', 'Modify request'),
        ('P2P', 'Purchase Request', 'Purchase Request Cancellation', 'Cancel request'),
        ('P2P', 'Procurement', 'Vendor Search', 'Find supplier'),
        ('P2P', 'Procurement', 'Vendor Registration', 'Register vendor'),
        ('P2P', 'Procurement', 'Vendor Approval', 'Approve vendor'),
        ('P2P', 'Procurement', 'Vendor Update', 'Update vendor'),
        ('P2P', 'Purchase Order', 'New Purchase Order', 'Create PO'),
        ('P2P', 'Purchase Order', 'PO Modification', 'Amend PO'),
        ('P2P', 'Purchase Order', 'PO Cancellation', 'Cancel PO'),
        ('P2P', 'Purchase Order', 'PO Approval', 'Approve PO'),
        ('P2P', 'Purchase Order', 'PO Status', 'PO status query'),
        ('P2P', 'Goods / Services', 'Goods Receipt', 'Receipt confirmation'),
        ('P2P', 'Goods / Services', 'Delivery Delay', 'Delivery delay'),
        ('P2P', 'Goods / Services', 'Quantity Mismatch', 'Quantity mismatch'),
        ('P2P', 'Goods / Services', 'Quality Issue', 'Quality concern'),
        ('P2P', 'Invoice Processing', 'Vendor Invoice Submission', 'Submit invoice'),
        ('P2P', 'Invoice Processing', 'Invoice Correction', 'Correct invoice'),
        ('P2P', 'Invoice Processing', 'Invoice Verification', 'Verify invoice'),
        ('P2P', 'Invoice Processing', 'Invoice Approval', 'Approve invoice'),
        ('P2P', 'Payment', 'Payment Status', 'Payment inquiry'),
        ('P2P', 'Payment', 'Payment Delay', 'Delayed payment'),
        ('P2P', 'Payment', 'Payment Discrepancy', 'Amount/remittance mismatch'),
        ('P2P', 'Payment', 'Payment Confirmation', 'Confirm payment'),
        ('P2P', 'Procurement Support', 'Procurement Process Issue', 'Process help'),
        ('P2P', 'Procurement Support', 'Approval Workflow Issue', 'Workflow issue'),
        -- Presales
        ('Presales', 'Demo Request', 'Product Demo', 'Standard demo'),
        ('Presales', 'Demo Request', 'Customized Demo', 'Tailored demo'),
        ('Presales', 'Demo Request', 'Client Demo', 'Client-facing demo'),
        ('Presales', 'Demo Request', 'Demo Environment Setup', 'Prepare environment'),
        ('Presales', 'Proposal', 'Technical Proposal', 'Technical solution proposal'),
        ('Presales', 'Proposal', 'Commercial Proposal Support', 'Commercial inputs'),
        ('Presales', 'Proposal', 'RFP Response', 'RFP response'),
        ('Presales', 'Proposal', 'RFI Response', 'RFI response'),
        ('Presales', 'Proposal', 'RFQ Response', 'RFQ response'),
        ('Presales', 'Solution Design', 'Solution Architecture', 'High-level architecture'),
        ('Presales', 'Solution Design', 'Technical Architecture', 'Detailed architecture'),
        ('Presales', 'Solution Design', 'Workflow Design', 'Process design'),
        ('Presales', 'Solution Design', 'Integration Design', 'Integration design'),
        ('Presales', 'Requirement Analysis', 'Client Requirement Analysis', 'Analyze needs'),
        ('Presales', 'Requirement Analysis', 'Feasibility Study', 'Feasibility'),
        ('Presales', 'Requirement Analysis', 'Gap Analysis', 'Identify gaps'),
        ('Presales', 'Requirement Analysis', 'Requirement Documentation', 'Document requirements'),
        ('Presales', 'Proof of Concept', 'POC Request', 'Request POC'),
        ('Presales', 'Proof of Concept', 'POC Development', 'Build POC'),
        ('Presales', 'Proof of Concept', 'POC Modification', 'Change POC'),
        ('Presales', 'Product Support', 'Product Clarification', 'Clarify capability'),
        ('Presales', 'Product Support', 'Feature Explanation', 'Explain features'),
        ('Presales', 'Product Support', 'Technical Clarification', 'Technical question'),
        ('Presales', 'Documentation', 'Technical Documentation', 'Technical docs'),
        ('Presales', 'Documentation', 'Product Documentation', 'Product docs'),
        -- Finance & Accounts
        ('Finance & Accounts', 'Expense Management', 'Expense Reimbursement', 'Reimbursement'),
        ('Finance & Accounts', 'Expense Management', 'Expense Claim', 'Claim submission'),
        ('Finance & Accounts', 'Expense Management', 'Expense Correction', 'Correct claim'),
        ('Finance & Accounts', 'Expense Management', 'Expense Approval', 'Approve expense'),
        ('Finance & Accounts', 'Accounts Payable', 'Vendor Payment', 'Vendor payment'),
        ('Finance & Accounts', 'Accounts Payable', 'Outstanding Payment', 'Payment follow-up'),
        ('Finance & Accounts', 'Accounts Payable', 'Invoice Processing', 'Process invoice'),
        ('Finance & Accounts', 'Accounts Payable', 'Vendor Ledger', 'Vendor ledger query'),
        ('Finance & Accounts', 'Accounts Receivable', 'Customer Invoice', 'Create invoice'),
        ('Finance & Accounts', 'Accounts Receivable', 'Invoice Correction', 'Correct invoice'),
        ('Finance & Accounts', 'Accounts Receivable', 'Payment Receipt', 'Record receipt'),
        ('Finance & Accounts', 'Accounts Receivable', 'Outstanding Receivable', 'Customer balance'),
        ('Finance & Accounts', 'Payroll Support', 'Salary Discrepancy', 'Salary mismatch'),
        ('Finance & Accounts', 'Payroll Support', 'Salary Slip Query', 'Payslip query'),
        ('Finance & Accounts', 'Payroll Support', 'Deduction Clarification', 'Deduction query'),
        ('Finance & Accounts', 'Payroll Support', 'Payroll Correction', 'Payroll correction'),
        ('Finance & Accounts', 'Accounting', 'Journal Entry Request', 'Journal request'),
        ('Finance & Accounts', 'Accounting', 'Ledger Correction', 'Ledger correction'),
        ('Finance & Accounts', 'Accounting', 'Account Reconciliation', 'Reconcile account'),
        ('Finance & Accounts', 'Accounting', 'Financial Data Correction', 'Correct financial data'),
        ('Finance & Accounts', 'Taxation', 'GST Query', 'GST clarification'),
        ('Finance & Accounts', 'Taxation', 'TDS Query', 'TDS clarification'),
        ('Finance & Accounts', 'Taxation', 'Tax Documentation', 'Tax documents'),
        ('Finance & Accounts', 'Financial Reporting', 'Financial Report Request', 'Report request'),
        ('Finance & Accounts', 'Financial Reporting', 'Statement Request', 'Statement request'),
        ('Finance & Accounts', 'Financial Reporting', 'Audit Support', 'Audit support'),
        ('Finance & Accounts', 'Finance Support', 'Finance Clarification', 'General finance question'),
        ('Finance & Accounts', 'Finance Support', 'Payment Status', 'Payment status'),
        -- HR
        ('HR', 'Employee Information', 'Employee Data Update', 'Update employee profile'),
        ('HR', 'Employee Information', 'Personal Details Update', 'Personal details'),
        ('HR', 'Employee Information', 'Contact Information Update', 'Contact update'),
        ('HR', 'Employee Information', 'Bank Details Update', 'Bank detail change - secure workflow'),
        ('HR', 'Employee Information', 'Emergency Contact Update', 'Emergency contact'),
        ('HR', 'Attendance', 'Attendance Correction', 'Correct attendance'),
        ('HR', 'Attendance', 'Missing Punch', 'Missing punch'),
        ('HR', 'Attendance', 'Regularization', 'Regularization'),
        ('HR', 'Attendance', 'Shift Change', 'Shift request'),
        ('HR', 'Attendance', 'Work From Home Request', 'WFH request'),
        ('HR', 'Leave Management', 'Leave Balance Query', 'Leave balance'),
        ('HR', 'Leave Management', 'Leave Cancellation', 'Cancel leave'),
        ('HR', 'Leave Management', 'Leave Correction', 'Correct leave'),
        ('HR', 'Leave Management', 'Leave Policy Clarification', 'Policy query'),
        ('HR', 'Employee Documents', 'Experience Letter', 'Experience letter'),
        ('HR', 'Employee Documents', 'Employment Letter', 'Employment letter'),
        ('HR', 'Employee Documents', 'Salary Certificate', 'Salary certificate'),
        ('HR', 'Employee Documents', 'ID Card Request', 'ID card'),
        ('HR', 'Employee Documents', 'Document Correction', 'Correct HR document'),
        ('HR', 'Onboarding', 'New Employee Onboarding', 'Onboarding workflow'),
        ('HR', 'Onboarding', 'Joining Formalities', 'Joining steps'),
        ('HR', 'Onboarding', 'Document Submission', 'Submit docs'),
        ('HR', 'Onboarding', 'Employee Access Request', 'Access coordination'),
        ('HR', 'Offboarding', 'Resignation Support', 'Resignation assistance'),
        ('HR', 'Offboarding', 'Exit Process Query', 'Exit query'),
        ('HR', 'Offboarding', 'Full & Final Settlement', 'F&F query'),
        ('HR', 'Offboarding', 'Relieving Letter', 'Relieving letter'),
        ('HR', 'Offboarding', 'Exit Documents', 'Exit documents'),
        ('HR', 'Employee Relations', 'Workplace Concern', 'Workplace concern'),
        ('HR', 'Employee Relations', 'Grievance', 'Formal grievance'),
        ('HR', 'Employee Relations', 'Conflict Resolution', 'Conflict help'),
        ('HR', 'Employee Relations', 'Policy Complaint', 'Policy complaint'),
        ('HR', 'Training', 'Training Request', 'Training request'),
        ('HR', 'Training', 'Learning Assistance', 'Learning support'),
        ('HR', 'Training', 'Training Enrollment', 'Training enrollment'),
        ('HR', 'HR Support', 'HR Policy Clarification', 'Policy query'),
        ('HR', 'HR Support', 'Benefits Clarification', 'Benefits query'),
        ('HR', 'HR Support', 'General HR Query', 'General HR'),
        -- IT / Infrastructure
        ('IT / Infrastructure', 'Hardware', 'Laptop Issue', 'Laptop support'),
        ('IT / Infrastructure', 'Hardware', 'Desktop Issue', 'Desktop support'),
        ('IT / Infrastructure', 'Hardware', 'Monitor Issue', 'Monitor support'),
        ('IT / Infrastructure', 'Hardware', 'Keyboard / Mouse Issue', 'Peripheral'),
        ('IT / Infrastructure', 'Hardware', 'Printer Issue', 'Printer support'),
        ('IT / Infrastructure', 'Hardware', 'Hardware Replacement', 'Replacement'),
        ('IT / Infrastructure', 'Software', 'Software Installation', 'Install software'),
        ('IT / Infrastructure', 'Software', 'Software License', 'License request'),
        ('IT / Infrastructure', 'Software', 'Application Error', 'Application issue'),
        ('IT / Infrastructure', 'Software', 'System Update', 'Update'),
        ('IT / Infrastructure', 'Access Management', 'New Account', 'Create account'),
        ('IT / Infrastructure', 'Access Management', 'Account Unlock', 'Unlock'),
        ('IT / Infrastructure', 'Access Management', 'Password Reset', 'Password support'),
        ('IT / Infrastructure', 'Access Management', 'Access Permission', 'Permission request'),
        ('IT / Infrastructure', 'Access Management', 'Access Removal', 'Remove access'),
        ('IT / Infrastructure', 'Network', 'Internet Issue', 'Internet connectivity'),
        ('IT / Infrastructure', 'Network', 'Wi-Fi Issue', 'Wireless'),
        ('IT / Infrastructure', 'Network', 'VPN Issue', 'VPN'),
        ('IT / Infrastructure', 'Network', 'LAN Issue', 'Wired network'),
        ('IT / Infrastructure', 'Security', 'Antivirus Issue', 'Endpoint protection'),
        ('IT / Infrastructure', 'Security', 'Security Incident', 'Security event'),
        ('IT / Infrastructure', 'Security', 'Suspicious Email', 'Phishing report'),
        ('IT / Infrastructure', 'Security', 'Access Security', 'Security access concern'),
        ('IT / Infrastructure', 'IT Support', 'Technical Assistance', 'General help'),
        ('IT / Infrastructure', 'IT Support', 'System Configuration', 'Configuration'),
        ('IT / Infrastructure', 'IT Support', 'Device Setup', 'Device setup'),
        -- Administration / Facilities
        ('Administration / Facilities', 'Facilities', 'Office Maintenance', 'Maintenance request'),
        ('Administration / Facilities', 'Facilities', 'Electrical Issue', 'Electrical maintenance'),
        ('Administration / Facilities', 'Facilities', 'AC / HVAC Issue', 'AC/heating'),
        ('Administration / Facilities', 'Facilities', 'Water / Plumbing Issue', 'Plumbing'),
        ('Administration / Facilities', 'Facilities', 'Cleaning Request', 'Housekeeping'),
        ('Administration / Facilities', 'Facilities', 'Furniture Request', 'Furniture'),
        ('Administration / Facilities', 'Office Services', 'Meeting Room Booking', 'Meeting room'),
        ('Administration / Facilities', 'Office Services', 'Visitor Arrangement', 'Visitor support'),
        ('Administration / Facilities', 'Office Services', 'Office Supplies', 'Stationery'),
        ('Administration / Facilities', 'Office Services', 'Seating Change', 'Seat change'),
        ('Administration / Facilities', 'Assets', 'Asset Allocation', 'Allocate asset'),
        ('Administration / Facilities', 'Assets', 'Asset Return', 'Return asset'),
        ('Administration / Facilities', 'Assets', 'Asset Repair', 'Repair asset'),
        ('Administration / Facilities', 'Assets', 'Asset Inventory Correction', 'Inventory correction'),
        -- Common types (guide section 4): offered by General Support, where that department exists.
        -- "General Request" is also offered by every department below.
        ('General Support', 'General Request', 'General Assistance', 'Request does not fit a service type'),
        ('General Support', 'General Request', 'Information Request', 'Information needed'),
        ('General Support', 'General Request', 'Clarification', 'Clarify process/service'),
        ('General Support', 'Access Request', 'New Access', 'Access to system/resource'),
        ('General Support', 'Access Request', 'Access Modification', 'Change permission'),
        ('General Support', 'Access Request', 'Access Removal', 'Remove access'),
        ('General Support', 'Change Request', 'Process Change', 'Change process'),
        ('General Support', 'Change Request', 'Configuration Change', 'Change configuration'),
        ('General Support', 'Change Request', 'Data Change', 'Authorized data correction'),
        ('General Support', 'Incident', 'Service Disruption', 'Service unavailable/impaired'),
        ('General Support', 'Incident', 'Unexpected Error', 'Unexpected error'),
        ('General Support', 'Incident', 'Operational Issue', 'Operational impact'),
        ('General Support', 'Complaint', 'Service Complaint', 'Complaint about service'),
        ('General Support', 'Complaint', 'Process Complaint', 'Complaint about process'),
        ('General Support', 'Suggestion', 'Process Improvement', 'Improve process'),
        ('General Support', 'Suggestion', 'System Improvement', 'Improve system')
    ) AS v(department, type_name, category, description)
    LOOP
        SELECT id INTO v_dept FROM departments WHERE lower(trim(department_name)) = lower(r.department)
        ORDER BY id LIMIT 1;
        IF v_dept IS NULL THEN
            CONTINUE;
        END IF;

        SELECT id INTO v_type FROM ticket_types WHERE lower(name) = lower(r.type_name);
        IF v_type IS NULL THEN
            INSERT INTO ticket_types (name, department_id, lifecycle_status, audience, default_confidentiality)
            VALUES (r.type_name, v_dept, 'PUBLISHED', 'ALL',
                    CASE WHEN r.type_name IN ('Employee Relations', 'Payroll Support') THEN 'RESTRICTED' ELSE 'STANDARD' END)
            RETURNING id INTO v_type;
        END IF;

        INSERT INTO department_ticket_types (department_id, ticket_type_id, sort_order)
        VALUES (v_dept, v_type, r.ord)
        ON CONFLICT DO NOTHING;

        IF NOT EXISTS (SELECT 1 FROM categories
                       WHERE ticket_type_id = v_type AND parent_category_id IS NULL
                         AND lower(name) = lower(r.category)) THEN
            INSERT INTO categories (ticket_type_id, name, description, active, sort_order)
            VALUES (v_type, r.category, r.description, true, r.ord);
        END IF;
    END LOOP;

    -- "General Request" is the catch-all, so every seeded department offers it, after its own types.
    INSERT INTO department_ticket_types (department_id, ticket_type_id, sort_order)
    SELECT dep.id, gt.id, 100000
    FROM departments dep
    JOIN ticket_types gt ON gt.name = 'General Request'
    WHERE lower(dep.department_name) IN ('software', 'sales', 'crm', 'p2p', 'presales', 'finance & accounts', 'hr',
                                         'it / infrastructure', 'administration / facilities')
    ON CONFLICT DO NOTHING;
END $$;
