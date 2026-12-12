-- ONB-18..ONB-24 (ADR-0040): each company's task types with their approval rule, files on tasks, AI-checked
-- approvals, the Day-1 sign-off and the packet's name.

-- Task types: a company's own list. kind = the built-in group a type belongs to (who may see what, dashboard).
CREATE TABLE onboarding_task_type (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    name VARCHAR(80) NOT NULL,
    kind VARCHAR(30) NOT NULL,
    approval_level VARCHAR(20) NOT NULL,
    approver_id BINARY(16) NULL,
    backup_approver_id BINARY(16) NULL,
    position INT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    UNIQUE KEY uq_onb_type_name (company_id, name),
    CONSTRAINT fk_onb_type_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE,
    CONSTRAINT fk_onb_type_approver FOREIGN KEY (approver_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT fk_onb_type_backup FOREIGN KEY (backup_approver_id) REFERENCES app_user (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- The default list, for every company there is now (new companies get it when they are created).
INSERT INTO onboarding_task_type (id, company_id, name, kind, approval_level, position, active, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), c.id, d.name, d.kind, d.level, d.pos, TRUE, NOW(6), NOW(6)
FROM company c
CROSS JOIN (
    SELECT 'HR' AS name, 'PAPERWORK' AS kind, 'AI_CHECKED' AS level, 1 AS pos
    UNION ALL SELECT 'Finance', 'PAYROLL', 'HUMAN', 2
    UNION ALL SELECT 'Insurance', 'INSURANCE', 'AI_CHECKED', 3
    UNION ALL SELECT 'Infra', 'IT_EQUIPMENT', 'AI_CHECKED', 4
    UNION ALL SELECT 'IT access', 'ACCESS', 'AI_CHECKED', 5
    UNION ALL SELECT 'Client', 'CLIENT', 'HUMAN', 6
    UNION ALL SELECT 'Legal', 'PAPERWORK', 'HUMAN', 7
    UNION ALL SELECT 'Team', 'TEAM', 'NONE', 8
    UNION ALL SELECT 'Training', 'TRAINING', 'NONE', 9
    UNION ALL SELECT 'Other', 'OTHER', 'NONE', 10
) d;

-- Files: attachments on template tasks (forms, policies) and on packet tasks (those, plus proof of work done).
-- Tasks list them in files_json; the bytes live here once.
CREATE TABLE onboarding_file (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    data LONGBLOB NOT NULL,
    uploaded_by VARCHAR(254) NULL,
    uploaded_at TIMESTAMP(6) NOT NULL,
    INDEX ix_onb_file_company (company_id),
    CONSTRAINT fk_onb_file_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Template tasks: type, what "done" means (checked by the AI), an approval override, files.
ALTER TABLE onboarding_template_task
    ADD COLUMN type_id BINARY(16) NULL,
    ADD COLUMN done_means TEXT NULL,
    ADD COLUMN approval_level VARCHAR(20) NULL,
    ADD COLUMN approver_id BINARY(16) NULL,
    ADD COLUMN files_json TEXT NULL;

-- Packet tasks: the same, plus where the approval stands.
ALTER TABLE onboarding_task
    ADD COLUMN type_id BINARY(16) NULL,
    ADD COLUMN done_means TEXT NULL,
    ADD COLUMN approval_level VARCHAR(20) NULL,
    ADD COLUMN approver_id BINARY(16) NULL,
    ADD COLUMN files_json TEXT NULL,
    ADD COLUMN submitted_at TIMESTAMP(6) NULL,
    ADD COLUMN check_json TEXT NULL,
    ADD COLUMN approved_by_id BINARY(16) NULL,
    ADD COLUMN approved_by_ai BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN approved_at TIMESTAMP(6) NULL,
    ADD COLUMN undo_until TIMESTAMP(6) NULL,
    ADD COLUMN sent_back_reason VARCHAR(1000) NULL,
    ADD COLUMN sent_back_at TIMESTAMP(6) NULL,
    ADD INDEX ix_onb_task_status (status);

-- Packets: a name, add-on templates, and the super admin's Day-1 sign-off.
ALTER TABLE onboarding_packet
    ADD COLUMN name VARCHAR(250) NULL,
    ADD COLUMN signed_off_at TIMESTAMP(6) NULL,
    ADD COLUMN signed_off_by_id BINARY(16) NULL;

-- Existing tasks take the default type of their group (Paperwork is HR, not Legal).
UPDATE onboarding_template_task t
JOIN onboarding_task_type y ON y.company_id = t.company_id
 AND y.name = CASE t.category WHEN 'PAPERWORK' THEN 'HR' WHEN 'PAYROLL' THEN 'Finance' WHEN 'INSURANCE' THEN 'Insurance'
     WHEN 'IT_EQUIPMENT' THEN 'Infra' WHEN 'ACCESS' THEN 'IT access' WHEN 'CLIENT' THEN 'Client' WHEN 'TEAM' THEN 'Team'
     WHEN 'TRAINING' THEN 'Training' ELSE 'Other' END
SET t.type_id = y.id;
UPDATE onboarding_task t
JOIN onboarding_task_type y ON y.company_id = t.company_id
 AND y.name = CASE t.category WHEN 'PAPERWORK' THEN 'HR' WHEN 'PAYROLL' THEN 'Finance' WHEN 'INSURANCE' THEN 'Insurance'
     WHEN 'IT_EQUIPMENT' THEN 'Infra' WHEN 'ACCESS' THEN 'IT access' WHEN 'CLIENT' THEN 'Client' WHEN 'TEAM' THEN 'Team'
     WHEN 'TRAINING' THEN 'Training' ELSE 'Other' END
SET t.type_id = y.id;

-- CodeWalnut's starter template: what "done" means for the laptop and payroll tasks, for the AI to check.
SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');
UPDATE onboarding_template_task SET done_means = CONCAT('Asset tag of the laptop is recorded', CHAR(10),
       'Signed handover form is attached')
 WHERE company_id = @cw AND category = 'IT_EQUIPMENT' AND done_by = 'STAFF' AND done_means IS NULL;
UPDATE onboarding_template_task SET done_means = CONCAT('Name on the cheque matches the new hire', CHAR(10),
       'IFSC code is given')
 WHERE company_id = @cw AND category = 'PAYROLL' AND done_by = 'NEW_HIRE' AND done_means IS NULL;
UPDATE onboarding_template_task SET done_means = CONCAT('Employee is set up in payroll', CHAR(10),
       'Bank details match the cancelled cheque')
 WHERE company_id = @cw AND category = 'PAYROLL' AND done_by = 'STAFF' AND done_means IS NULL;
