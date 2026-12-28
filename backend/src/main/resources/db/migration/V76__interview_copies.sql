-- INT-58: people who are copied on every email to the interviewers, whoever books.
ALTER TABLE company_member ADD COLUMN interview_copies BOOLEAN NOT NULL DEFAULT FALSE;
