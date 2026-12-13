-- ONB-29..33 (ADR-0042): the Induction Program. One task in a packet is the induction; its sessions (agentic
-- engineering, great pull requests, tech stack, client, domain, architecture...) are run by trainers over Google
-- Meet, with materials, the Fathom recording, a quiz and an exercise. A named mentor guides the new hire.

ALTER TABLE onboarding_packet ADD COLUMN mentor_id BINARY(16) NULL AFTER created_by_id;

-- An induction task's checklist lines (template) are its session titles; a packet's induction task has sessions.
ALTER TABLE onboarding_template_task ADD COLUMN induction BOOLEAN NOT NULL DEFAULT FALSE AFTER subtasks_json;
ALTER TABLE onboarding_task ADD COLUMN induction BOOLEAN NOT NULL DEFAULT FALSE AFTER subtasks_json;

CREATE TABLE induction_session (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    packet_id BINARY(16) NOT NULL,
    task_id BINARY(16) NOT NULL,
    position INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    trainer_id BINARY(16) NULL,
    planned_date DATE NULL,
    duration_minutes INT NOT NULL DEFAULT 60,
    -- PLANNED (no time yet), SCHEDULED (Meet invite sent), HELD (the session took place).
    status VARCHAR(20) NOT NULL DEFAULT 'PLANNED',
    starts_at TIMESTAMP(6) NULL,
    meet_link VARCHAR(500) NULL,
    calendar_event_id VARCHAR(255) NULL,
    calendar_link VARCHAR(1000) NULL,
    scheduled_by VARCHAR(254) NULL,
    held_at TIMESTAMP(6) NULL,
    materials_json TEXT NULL,
    recording_url VARCHAR(1000) NULL,
    transcript MEDIUMTEXT NULL,
    recording_summary TEXT NULL,
    -- The quiz: questions with the right answers, never sent to the new hire.
    quiz_json TEXT NULL,
    pass_mark INT NOT NULL DEFAULT 70,
    quiz_score INT NULL,
    quiz_attempts INT NOT NULL DEFAULT 0,
    quiz_passed_at TIMESTAMP(6) NULL,
    exercise_prompt TEXT NULL,
    exercise_good TEXT NULL,
    -- SUBMITTED, ACCEPTED or SENT_BACK.
    exercise_status VARCHAR(20) NULL,
    exercise_answer TEXT NULL,
    exercise_link VARCHAR(1000) NULL,
    exercise_submitted_at TIMESTAMP(6) NULL,
    exercise_check_json TEXT NULL,
    exercise_reviewed_by_id BINARY(16) NULL,
    exercise_reviewed_at TIMESTAMP(6) NULL,
    exercise_comment VARCHAR(1000) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_induction_packet (packet_id, position),
    INDEX ix_induction_task (task_id),
    INDEX ix_induction_trainer (trainer_id),
    INDEX ix_induction_company (company_id),
    CONSTRAINT fk_induction_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE,
    CONSTRAINT fk_induction_packet FOREIGN KEY (packet_id) REFERENCES onboarding_packet (id) ON DELETE CASCADE,
    CONSTRAINT fk_induction_task FOREIGN KEY (task_id) REFERENCES onboarding_task (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- CodeWalnut's starter template gets the Induction Program as its own step, before the self-study steps.
-- Skipped if the template was renamed. Packets already started can add it from the packet page.
SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');
SET @tpl = (SELECT id FROM onboarding_template WHERE company_id = @cw AND name = 'CodeWalnut engineer (India)' LIMIT 1);
SET @training = (SELECT id FROM onboarding_task_type WHERE company_id = @cw AND name = 'Training' LIMIT 1);
SET @at = (SELECT MIN(position) FROM onboarding_template_task WHERE template_id = @tpl AND step = 'Agentic engineering');
SET @at = COALESCE(@at, (SELECT COALESCE(MAX(position), 0) + 1 FROM onboarding_template_task WHERE template_id = @tpl));

UPDATE onboarding_template_task SET position = position + 1 WHERE template_id = @tpl AND position >= @at;

INSERT INTO onboarding_template_task
    (id, company_id, template_id, position, step, title, description, subtasks_json, induction, category, type_id,
     default_assignee_id, due_offset_days, done_by, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, @at, 'Induction program', 'Induction program',
       'Live sessions with CodeWalnut trainers before Day 1, each with materials, the recording, a quiz and an exercise.',
       JSON_ARRAY('Agentic engineering', 'Great pull requests', 'Tech stack training',
                  'Client culture and stakeholders', 'Domain training', 'Architecture walkthrough'),
       TRUE, 'TRAINING', @training, NULL, -1, 'STAFF', NOW(6), NOW(6)
FROM DUAL
WHERE @tpl IS NOT NULL;
