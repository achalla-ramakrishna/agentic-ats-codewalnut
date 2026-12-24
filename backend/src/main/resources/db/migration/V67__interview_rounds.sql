-- INT-40: which round an interview is (IN_PERSON or HR). Null for interviews without a named round, as before.
ALTER TABLE interview ADD COLUMN interview_round VARCHAR(20) NULL;
ALTER TABLE interview_request ADD COLUMN interview_round VARCHAR(20) NULL;

-- INT-48: the recording's share link (e.g. Fathom) and its transcript, for the next interviewers. Staff only.
ALTER TABLE interview ADD COLUMN recording_url VARCHAR(1000) NULL;
ALTER TABLE interview ADD COLUMN transcript MEDIUMTEXT NULL;
