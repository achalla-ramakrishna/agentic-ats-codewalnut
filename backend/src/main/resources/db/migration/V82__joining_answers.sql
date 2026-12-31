-- CAND-14: what the candidate answered on the page where they give their free times, before the call: when they can join, notice,
-- salaries, other offers. Pay in it is shown only to those who may see it, through "Will they join?" (CAND-13).
ALTER TABLE interview_request
    ADD COLUMN joining_json TEXT NULL,
    ADD COLUMN joining_at DATETIME(6) NULL;
