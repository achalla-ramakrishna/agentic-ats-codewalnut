-- Onboarding (ONB-01…): reusable templates of tasks, and one packet per new hire whose tasks are copied from a
-- template and assigned to people (ADR-0032).

CREATE TABLE onboarding_template (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    description TEXT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(254) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE onboarding_template_task (
    id BINARY(16) NOT NULL PRIMARY KEY,
    template_id BINARY(16) NOT NULL,
    position INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    category VARCHAR(30) NOT NULL,
    -- Who usually does this task (e.g. the insurance owner); the packet's creator can change it per hire.
    default_assignee_id BINARY(16) NULL,
    -- Due this many days from the joining date (negative = before joining); NULL = no due date.
    due_offset_days INT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_onb_template_task_template FOREIGN KEY (template_id) REFERENCES onboarding_template (id) ON DELETE CASCADE,
    CONSTRAINT fk_onb_template_task_assignee FOREIGN KEY (default_assignee_id) REFERENCES app_user (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE onboarding_packet (
    id BINARY(16) NOT NULL PRIMARY KEY,
    template_id BINARY(16) NULL,
    -- The template's name when the packet was created, so later renames don't rewrite history.
    template_name VARCHAR(200) NULL,
    application_id BINARY(16) NULL,
    new_hire_name VARCHAR(200) NOT NULL,
    new_hire_email VARCHAR(254) NULL,
    job_title VARCHAR(200) NULL,
    client_name VARCHAR(200) NULL,
    joining_date DATE NULL,
    status VARCHAR(20) NOT NULL,
    created_by_id BINARY(16) NOT NULL,
    completed_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_onb_packet_status (status, created_at),
    CONSTRAINT fk_onb_packet_template FOREIGN KEY (template_id) REFERENCES onboarding_template (id) ON DELETE SET NULL,
    CONSTRAINT fk_onb_packet_application FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE SET NULL,
    CONSTRAINT fk_onb_packet_creator FOREIGN KEY (created_by_id) REFERENCES app_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE onboarding_task (
    id BINARY(16) NOT NULL PRIMARY KEY,
    packet_id BINARY(16) NOT NULL,
    position INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    category VARCHAR(30) NOT NULL,
    assignee_id BINARY(16) NULL,
    due_date DATE NULL,
    status VARCHAR(20) NOT NULL,
    note TEXT NULL,
    completed_by_id BINARY(16) NULL,
    completed_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_onb_task_assignee (assignee_id, status),
    CONSTRAINT fk_onb_task_packet FOREIGN KEY (packet_id) REFERENCES onboarding_packet (id) ON DELETE CASCADE,
    CONSTRAINT fk_onb_task_assignee FOREIGN KEY (assignee_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT fk_onb_task_completed_by FOREIGN KEY (completed_by_id) REFERENCES app_user (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- A starting template for CodeWalnut's engineers; admins edit it or add their own.
SET @tpl = UUID_TO_BIN(UUID());
INSERT INTO onboarding_template (id, name, description, active, created_by, created_at, updated_at)
VALUES (@tpl, 'CodeWalnut engineer (India)',
        'Full-time software engineers joining CodeWalnut in India, including those deployed on client projects.',
        TRUE, NULL, NOW(6), NOW(6));

INSERT INTO onboarding_template_task
    (id, template_id, position, title, description, category, default_assignee_id, due_offset_days, created_at, updated_at)
VALUES
    (UUID_TO_BIN(UUID()), @tpl, 1, 'Employment application form', 'Collect the completed and signed employment application form from the new hire.', 'PAPERWORK', NULL, -7, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 2, 'Personal documents and background check', 'Education certificates, previous employment letters and ID proof; start the background check.', 'PAPERWORK', NULL, -7, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 3, 'Payroll information', 'Collect PAN, bank account and UAN; set up the salary structure in payroll.', 'PAYROLL', NULL, -5, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 4, 'Health insurance application', 'Collect the health insurance application with dependants and enrol the new hire.', 'INSURANCE', NULL, -3, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 5, 'NDA and IP assignment', 'Get the NDA and IP assignment agreement signed.', 'PAPERWORK', NULL, -3, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 6, 'Laptop and accessories', 'Prepare the laptop and accessories, record the serial number and hand them over.', 'IT_EQUIPMENT', NULL, -1, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 7, 'Accounts and software access', 'Google Workspace, GitHub, Slack, Jira and a Claude Code seat.', 'ACCESS', NULL, -1, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 8, 'Assign a buddy', 'Pick a senior engineer as buddy and introduce them before Day 1.', 'TEAM', NULL, -1, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 9, 'Day-1 welcome and induction', 'Welcome, company introduction, policies and ways of working.', 'TRAINING', NULL, 0, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 10, 'Agentic engineering practices', 'Training on working with coding agents: Claude Code, CLAUDE.md, skills and reviewing agent output.', 'TRAINING', NULL, 3, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 11, 'How to raise a great PR', 'Small commits, clear descriptions, tests and responding to review; raise a practice PR.', 'TRAINING', NULL, 5, NOW(6), NOW(6)),
    (UUID_TO_BIN(UUID()), @tpl, 12, 'Client and project onboarding', 'Client induction, domain training, stakeholder introductions and the project architecture walkthrough.', 'CLIENT', NULL, 7, NOW(6), NOW(6));
