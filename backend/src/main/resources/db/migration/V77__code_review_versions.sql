-- ASMT-59: a new review of a coding assignment no longer replaces the last one: every finished score sheet stays, with its own number and
-- address. At most one row per assignment has no sheet yet: the review that is running, or that couldn't be done.
ALTER TABLE code_review
    ADD COLUMN version INT NOT NULL DEFAULT 1,
    -- The points that could be judged: 100 for a full score. Less when something wasn't asked for or couldn't be assessed.
    ADD COLUMN most INT NULL,
    ADD COLUMN tests_run_by VARCHAR(254) NULL,
    ADD COLUMN tests_run_at DATETIME(6) NULL,
    ADD COLUMN tests_passed BOOLEAN NULL,
    ADD COLUMN tests_note VARCHAR(1000) NULL,
    ADD CONSTRAINT uq_code_review_version UNIQUE (take_home_id, version);

ALTER TABLE code_review DROP INDEX uq_code_review_take_home;

UPDATE code_review SET most = 100 WHERE sheet_json IS NOT NULL;

-- Until now a repeated review that failed or was still running kept its number and the earlier sheet: that sheet is what counts.
UPDATE code_review SET status = 'DONE', problem = NULL WHERE sheet_json IS NOT NULL AND status <> 'DONE';
