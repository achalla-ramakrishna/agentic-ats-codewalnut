-- ASMT-54: who reviews an opening's coding assignments; null until someone is chosen.
ALTER TABLE job_opening ADD COLUMN code_reviewer_email VARCHAR(254) NULL;

-- INT-50: the detailed feedback form's extra answers (the reason, coding notes, does the AI interview match, for HR). Staff only.
ALTER TABLE interview_feedback ADD COLUMN detail_json MEDIUMTEXT NULL;
