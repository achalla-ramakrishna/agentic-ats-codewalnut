-- One platform, many companies (ADR-0034, ADR-0035). Companies, the modules each one has, its Google domains and
-- its members with their roles. Every company-owned table gets company_id; existing rows belong to CodeWalnut,
-- the first company. Users stay one global Google identity; roles move from app_user_role to company_member_role.

CREATE TABLE company (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    slug VARCHAR(60) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_company_slug UNIQUE (slug)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE company_module (
    company_id BINARY(16) NOT NULL,
    module VARCHAR(30) NOT NULL,
    PRIMARY KEY (company_id, module),
    CONSTRAINT fk_company_module_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE company_domain (
    company_id BINARY(16) NOT NULL,
    domain VARCHAR(253) NOT NULL,
    PRIMARY KEY (company_id, domain),
    CONSTRAINT uk_company_domain UNIQUE (domain),
    CONSTRAINT fk_company_domain_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE company_member (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    user_id BINARY(16) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_company_member UNIQUE (company_id, user_id),
    CONSTRAINT fk_company_member_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_company_member_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE company_member_role (
    member_id BINARY(16) NOT NULL,
    role VARCHAR(30) NOT NULL,
    PRIMARY KEY (member_id, role),
    CONSTRAINT fk_company_member_role_member FOREIGN KEY (member_id) REFERENCES company_member (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');

INSERT INTO company (id, name, slug, status, created_at, updated_at)
VALUES (@cw, 'CodeWalnut', 'codewalnut', 'ACTIVE', NOW(6), NOW(6));
INSERT INTO company_module (company_id, module) VALUES (@cw, 'HIRE'), (@cw, 'ONBOARD');
INSERT INTO company_domain (company_id, domain) VALUES (@cw, 'codewalnut.com');

-- Platform (super) admins run the platform itself. Today's admins are CodeWalnut, the platform's operator.
ALTER TABLE app_user
    ADD COLUMN platform_admin BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN last_company_id BINARY(16) NULL;
UPDATE app_user u SET platform_admin = TRUE
WHERE EXISTS (SELECT 1 FROM app_user_role r WHERE r.user_id = u.id AND r.role = 'ADMIN');

-- Every existing user becomes a CodeWalnut member with the roles they hold today; deactivated users stay inactive.
INSERT INTO company_member (id, company_id, user_id, active, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), @cw, u.id, u.active, NOW(6), NOW(6) FROM app_user u;
INSERT INTO company_member_role (member_id, role)
SELECT m.id, r.role FROM app_user_role r JOIN company_member m ON m.user_id = r.user_id AND m.company_id = @cw;
UPDATE app_user SET last_company_id = @cw;
-- Kept, not dropped, so the roles before this migration can be restored by hand if ever needed.
RENAME TABLE app_user_role TO app_user_role_before_v34;

ALTER TABLE admin_update ADD COLUMN company_id BINARY(16) NULL;
UPDATE admin_update SET company_id = @cw;
ALTER TABLE admin_update MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_admin_update_company (company_id),
    ADD CONSTRAINT fk_admin_update_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE ai_interview_verdict ADD COLUMN company_id BINARY(16) NULL;
UPDATE ai_interview_verdict SET company_id = @cw;
ALTER TABLE ai_interview_verdict MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_ai_interview_verdict_company (company_id),
    ADD CONSTRAINT fk_ai_interview_verdict_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE application ADD COLUMN company_id BINARY(16) NULL;
UPDATE application SET company_id = @cw;
ALTER TABLE application MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_application_company (company_id),
    ADD CONSTRAINT fk_application_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE application_event ADD COLUMN company_id BINARY(16) NULL;
UPDATE application_event SET company_id = @cw;
ALTER TABLE application_event MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_application_event_company (company_id),
    ADD CONSTRAINT fk_application_event_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE ask_conversation ADD COLUMN company_id BINARY(16) NULL;
UPDATE ask_conversation SET company_id = @cw;
ALTER TABLE ask_conversation MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_ask_conversation_company (company_id),
    ADD CONSTRAINT fk_ask_conversation_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE assessment ADD COLUMN company_id BINARY(16) NULL;
UPDATE assessment SET company_id = @cw;
ALTER TABLE assessment MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_assessment_company (company_id),
    ADD CONSTRAINT fk_assessment_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE assessment_invite ADD COLUMN company_id BINARY(16) NULL;
UPDATE assessment_invite SET company_id = @cw;
ALTER TABLE assessment_invite MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_assessment_invite_company (company_id),
    ADD CONSTRAINT fk_assessment_invite_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE assessment_question ADD COLUMN company_id BINARY(16) NULL;
UPDATE assessment_question SET company_id = @cw;
ALTER TABLE assessment_question MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_assessment_question_company (company_id),
    ADD CONSTRAINT fk_assessment_question_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE audit_log ADD COLUMN company_id BINARY(16) NULL;
UPDATE audit_log SET company_id = @cw;
ALTER TABLE audit_log MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_audit_log_company (company_id),
    ADD CONSTRAINT fk_audit_log_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE bank_question ADD COLUMN company_id BINARY(16) NULL;
UPDATE bank_question SET company_id = @cw;
ALTER TABLE bank_question MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_bank_question_company (company_id),
    ADD CONSTRAINT fk_bank_question_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE booking_link ADD COLUMN company_id BINARY(16) NULL;
UPDATE booking_link SET company_id = @cw;
ALTER TABLE booking_link MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_booking_link_company (company_id),
    ADD CONSTRAINT fk_booking_link_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE candidate ADD COLUMN company_id BINARY(16) NULL;
UPDATE candidate SET company_id = @cw;
ALTER TABLE candidate MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_candidate_company (company_id),
    ADD CONSTRAINT fk_candidate_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE candidate_account ADD COLUMN company_id BINARY(16) NULL;
UPDATE candidate_account SET company_id = @cw;
ALTER TABLE candidate_account MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_candidate_account_company (company_id),
    ADD CONSTRAINT fk_candidate_account_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE candidate_document ADD COLUMN company_id BINARY(16) NULL;
UPDATE candidate_document SET company_id = @cw;
ALTER TABLE candidate_document MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_candidate_document_company (company_id),
    ADD CONSTRAINT fk_candidate_document_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE candidate_insight ADD COLUMN company_id BINARY(16) NULL;
UPDATE candidate_insight SET company_id = @cw;
ALTER TABLE candidate_insight MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_candidate_insight_company (company_id),
    ADD CONSTRAINT fk_candidate_insight_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE client ADD COLUMN company_id BINARY(16) NULL;
UPDATE client SET company_id = @cw;
ALTER TABLE client MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_client_company (company_id),
    ADD CONSTRAINT fk_client_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE client_contact ADD COLUMN company_id BINARY(16) NULL;
UPDATE client_contact SET company_id = @cw;
ALTER TABLE client_contact MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_client_contact_company (company_id),
    ADD CONSTRAINT fk_client_contact_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE client_share ADD COLUMN company_id BINARY(16) NULL;
UPDATE client_share SET company_id = @cw;
ALTER TABLE client_share MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_client_share_company (company_id),
    ADD CONSTRAINT fk_client_share_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE codewalnut_resume ADD COLUMN company_id BINARY(16) NULL;
UPDATE codewalnut_resume SET company_id = @cw;
ALTER TABLE codewalnut_resume MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_codewalnut_resume_company (company_id),
    ADD CONSTRAINT fk_codewalnut_resume_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE coding_room ADD COLUMN company_id BINARY(16) NULL;
UPDATE coding_room SET company_id = @cw;
ALTER TABLE coding_room MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_coding_room_company (company_id),
    ADD CONSTRAINT fk_coding_room_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE document_request ADD COLUMN company_id BINARY(16) NULL;
UPDATE document_request SET company_id = @cw;
ALTER TABLE document_request MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_document_request_company (company_id),
    ADD CONSTRAINT fk_document_request_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview SET company_id = @cw;
ALTER TABLE interview MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_company (company_id),
    ADD CONSTRAINT fk_interview_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview_answer_check ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview_answer_check SET company_id = @cw;
ALTER TABLE interview_answer_check MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_answer_check_company (company_id),
    ADD CONSTRAINT fk_interview_answer_check_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview_feedback ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview_feedback SET company_id = @cw;
ALTER TABLE interview_feedback MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_feedback_company (company_id),
    ADD CONSTRAINT fk_interview_feedback_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview_kit ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview_kit SET company_id = @cw;
ALTER TABLE interview_kit MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_kit_company (company_id),
    ADD CONSTRAINT fk_interview_kit_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview_slot ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview_slot SET company_id = @cw;
ALTER TABLE interview_slot MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_slot_company (company_id),
    ADD CONSTRAINT fk_interview_slot_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE interview_video ADD COLUMN company_id BINARY(16) NULL;
UPDATE interview_video SET company_id = @cw;
ALTER TABLE interview_video MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_interview_video_company (company_id),
    ADD CONSTRAINT fk_interview_video_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE job_opening ADD COLUMN company_id BINARY(16) NULL;
UPDATE job_opening SET company_id = @cw;
ALTER TABLE job_opening MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_job_opening_company (company_id),
    ADD CONSTRAINT fk_job_opening_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE message ADD COLUMN company_id BINARY(16) NULL;
UPDATE message SET company_id = @cw;
ALTER TABLE message MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_message_company (company_id),
    ADD CONSTRAINT fk_message_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE onboarding_packet ADD COLUMN company_id BINARY(16) NULL;
UPDATE onboarding_packet SET company_id = @cw;
ALTER TABLE onboarding_packet MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_onboarding_packet_company (company_id),
    ADD CONSTRAINT fk_onboarding_packet_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE onboarding_task ADD COLUMN company_id BINARY(16) NULL;
UPDATE onboarding_task SET company_id = @cw;
ALTER TABLE onboarding_task MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_onboarding_task_company (company_id),
    ADD CONSTRAINT fk_onboarding_task_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE onboarding_template ADD COLUMN company_id BINARY(16) NULL;
UPDATE onboarding_template SET company_id = @cw;
ALTER TABLE onboarding_template MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_onboarding_template_company (company_id),
    ADD CONSTRAINT fk_onboarding_template_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE onboarding_template_task ADD COLUMN company_id BINARY(16) NULL;
UPDATE onboarding_template_task SET company_id = @cw;
ALTER TABLE onboarding_template_task MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_onboarding_template_task_company (company_id),
    ADD CONSTRAINT fk_onboarding_template_task_company FOREIGN KEY (company_id) REFERENCES company (id);

ALTER TABLE resume_intake ADD COLUMN company_id BINARY(16) NULL;
UPDATE resume_intake SET company_id = @cw;
ALTER TABLE resume_intake MODIFY company_id BINARY(16) NOT NULL,
    ADD INDEX ix_resume_intake_company (company_id),
    ADD CONSTRAINT fk_resume_intake_company FOREIGN KEY (company_id) REFERENCES company (id);

-- Names and emails that were unique across the app are now unique within a company.
ALTER TABLE client DROP INDEX uk_client_name, ADD CONSTRAINT uk_client_name UNIQUE (company_id, name);
ALTER TABLE candidate DROP INDEX uk_candidate_email, ADD CONSTRAINT uk_candidate_email UNIQUE (company_id, email);
ALTER TABLE bank_question DROP INDEX uk_bank_question_builtin,
    ADD CONSTRAINT uk_bank_question_builtin UNIQUE (company_id, builtin_key);
