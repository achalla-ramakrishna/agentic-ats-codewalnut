-- New-hire portal (ONB-11, ADR-0037). Some tasks are done by the new hire themselves: instead of a form, the task
-- lists what it asks for ("asks"), the new hire answers by uploading a document or saying it in their own words,
-- confirms what the AI read, and the confirmed answers are kept on the task.

-- STAFF (assigned to a person) or NEW_HIRE (the new hire does it in the portal).
ALTER TABLE onboarding_template_task
    ADD COLUMN done_by VARCHAR(20) NOT NULL DEFAULT 'STAFF',
    -- JSON list of {key, label, hint, type, documentKind, required}; NULL = nothing to collect.
    ADD COLUMN asks_json TEXT NULL;

ALTER TABLE onboarding_task
    ADD COLUMN done_by VARCHAR(20) NOT NULL DEFAULT 'STAFF',
    ADD COLUMN asks_json TEXT NULL,
    -- JSON object {askKey: value}; for document asks the value is the candidate_document id.
    ADD COLUMN answers_json TEXT NULL;

ALTER TABLE onboarding_packet
    ADD COLUMN new_hire_first_seen_at TIMESTAMP(6) NULL,
    ADD COLUMN new_hire_last_seen_at TIMESTAMP(6) NULL,
    ADD INDEX ix_onb_packet_new_hire_email (new_hire_email);

-- The onboarding handbook: short articles the new hire's questions are answered from, with the article as source.
CREATE TABLE onboarding_article (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    position INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    updated_by VARCHAR(254) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_onboarding_article_company (company_id, position),
    CONSTRAINT fk_onboarding_article_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- CodeWalnut's starter template: the new hire now gives their own details, documents, payroll and insurance
-- details in the portal; the staff tasks that use them stay with their owners. Packets already started keep
-- their copy. Skipped if the template was renamed or removed.
SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');
SET @tpl = (SELECT id FROM onboarding_template WHERE company_id = @cw AND name = 'CodeWalnut engineer (India)' LIMIT 1);
SET @first = (SELECT id FROM onboarding_template_task
              WHERE template_id = @tpl AND position = 1 AND title = 'Employment application form' LIMIT 1);

UPDATE onboarding_template_task SET position = position + 3 WHERE template_id = @tpl AND @first IS NOT NULL AND position >= 5;
UPDATE onboarding_template_task SET position = 7 WHERE template_id = @tpl AND @first IS NOT NULL AND position = 4;
UPDATE onboarding_template_task SET position = 5 WHERE template_id = @tpl AND @first IS NOT NULL AND position = 3;
UPDATE onboarding_template_task SET position = 3 WHERE template_id = @tpl AND @first IS NOT NULL AND position = 2;

UPDATE onboarding_template_task
SET title = 'Your employment details',
    description = 'Your details for the employment record. Upload your résumé or ID, or just tell us.',
    done_by = 'NEW_HIRE', due_offset_days = -10, default_assignee_id = NULL,
    asks_json = '[{"key":"full_name","label":"Full name as on your ID","type":"TEXT","required":true},{"key":"date_of_birth","label":"Date of birth","type":"DATE","required":true},{"key":"phone","label":"Mobile number","type":"TEXT","required":true},{"key":"current_address","label":"Current address","type":"LONG_TEXT","required":true},{"key":"permanent_address","label":"Permanent address","hint":"Say \\"same\\" if it is the same as your current address","type":"LONG_TEXT","required":false},{"key":"emergency_contact","label":"Emergency contact","hint":"Name, relation and phone number","type":"TEXT","required":true},{"key":"photo","label":"Passport-size photo","type":"DOCUMENT","documentKind":"PHOTO","required":true}]',
    updated_at = NOW(6)
WHERE id = @first;

UPDATE onboarding_template_task
SET description = 'Check the documents the new hire uploaded and start the background check.', updated_at = NOW(6)
WHERE template_id = @tpl AND @first IS NOT NULL AND title = 'Personal documents and background check';
UPDATE onboarding_template_task
SET description = 'Set up payroll from the payroll details and documents the new hire shared.', updated_at = NOW(6)
WHERE template_id = @tpl AND @first IS NOT NULL AND title = 'Payroll information';
UPDATE onboarding_template_task
SET description = 'Enrol the new hire and the family members they asked to cover.', updated_at = NOW(6)
WHERE template_id = @tpl AND @first IS NOT NULL AND title = 'Health insurance application';

INSERT INTO onboarding_template_task
    (id, company_id, template_id, position, title, description, category, default_assignee_id, due_offset_days,
     done_by, asks_json, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, 2, 'Your documents',
       'Upload your education and identity documents. Upload the masked Aadhaar (only the last 4 digits showing).',
       'PAPERWORK', NULL, -10, 'NEW_HIRE',
       '[{"key":"degree_certificate","label":"Degree certificate or final marksheet","type":"DOCUMENT","documentKind":"DEGREE_CERTIFICATE","required":true},{"key":"aadhaar","label":"Masked Aadhaar","type":"DOCUMENT","documentKind":"AADHAAR","required":true},{"key":"relieving_letter","label":"Relieving letter from your last employer","hint":"Skip if this is your first job","type":"DOCUMENT","documentKind":"OTHER","required":false}]',
       NOW(6), NOW(6)
FROM DUAL WHERE @first IS NOT NULL
UNION ALL
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, 4, 'Your payroll details',
       'So you are paid from your first month. Upload a cancelled cheque or the first page of your passbook and your PAN card; we read the bank details from them.',
       'PAYROLL', NULL, -7, 'NEW_HIRE',
       '[{"key":"bank_proof","label":"Cancelled cheque or passbook first page","type":"DOCUMENT","documentKind":"BANK_PROOF","required":true},{"key":"pan_card","label":"PAN card","type":"DOCUMENT","documentKind":"PAN","required":true},{"key":"account_holder","label":"Account holder name","type":"TEXT","required":true},{"key":"bank_name","label":"Bank and branch","type":"TEXT","required":true},{"key":"ifsc","label":"IFSC code","type":"TEXT","required":true},{"key":"uan","label":"UAN (PF number)","hint":"Only if you had PF at a previous job","type":"TEXT","required":false}]',
       NOW(6), NOW(6)
FROM DUAL WHERE @first IS NOT NULL
UNION ALL
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, 6, 'Who to cover in health insurance',
       'Tell us who to cover in the company health insurance, in your own words.',
       'INSURANCE', NULL, -7, 'NEW_HIRE',
       '[{"key":"dependants","label":"Family members to cover","hint":"Name, relation and date of birth of each; say \\"just me\\" if no one else","type":"LONG_TEXT","required":true},{"key":"nominee","label":"Nominee","hint":"Name and relation","type":"TEXT","required":true}]',
       NOW(6), NOW(6)
FROM DUAL WHERE @first IS NOT NULL;

-- A starter handbook for CodeWalnut, describing only how onboarding works here; HR adds company policies.
INSERT INTO onboarding_article (id, company_id, position, title, body, updated_by, created_at, updated_at) VALUES
(UUID_TO_BIN(UUID()), @cw, 1, 'How this portal works',
 'Everything you need to do before you join is on your welcome page, one step at a time. You never fill a form: upload a document or tell us in your own words, check what we read, and confirm. You can ask any question about joining at the bottom of the page; if we do not know the answer, we tell you who does.',
 NULL, NOW(6), NOW(6)),
(UUID_TO_BIN(UUID()), @cw, 2, 'Documents to keep ready',
 'A passport-size photo, your degree certificate or final marksheet, your masked Aadhaar (download it from the UIDAI website with only the last 4 digits showing), your PAN card, a cancelled cheque or the first page of your bank passbook, and the relieving letter from your last employer if you had one. Photos from your phone are fine if they are clear and the whole document is visible.',
 NULL, NOW(6), NOW(6)),
(UUID_TO_BIN(UUID()), @cw, 3, 'Who sees my details',
 'Your details are seen only by the people who need them: HR, and the person handling each task (for example payroll sees your bank details and insurance sees the family members you want covered). ID documents such as Aadhaar and PAN can be opened only by people allowed to see ID documents, and every time someone opens one it is recorded. We never store your Aadhaar, PAN or bank account number as text; they stay in the documents you upload.',
 NULL, NOW(6), NOW(6)),
(UUID_TO_BIN(UUID()), @cw, 4, 'What happens in your first week',
 'On Day 1 you get a welcome and induction: the company, policies and ways of working. Your laptop, accounts and a buddy (a senior engineer) are set up before you join. In your first week you are trained in agentic engineering practices (working with coding agents such as Claude Code) and how to raise a great pull request, followed by onboarding for your client and project: the client induction, domain training, introductions to stakeholders and a walkthrough of the architecture.',
 NULL, NOW(6), NOW(6));
