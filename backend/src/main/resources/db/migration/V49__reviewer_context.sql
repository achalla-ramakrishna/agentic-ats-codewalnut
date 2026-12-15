-- AINT-39: what reviewers judge answers against (must-haves and nice-to-haves, one per line), and named review lists.
ALTER TABLE job_opening ADD COLUMN must_haves TEXT NULL;
ALTER TABLE job_opening ADD COLUMN nice_to_haves TEXT NULL;
ALTER TABLE assessment_invite ADD COLUMN assigned_reviewer_email VARCHAR(254) NULL;
ALTER TABLE assessment_invite ADD COLUMN assigned_at TIMESTAMP(6) NULL;
CREATE INDEX idx_invite_assigned_reviewer ON assessment_invite (assigned_reviewer_email);
