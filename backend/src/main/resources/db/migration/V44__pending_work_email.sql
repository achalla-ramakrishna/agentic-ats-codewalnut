-- ONB-37: the company email waits until the email task's checklist is ticked (the account exists), then the new hire
-- switches to it.
ALTER TABLE onboarding_packet ADD COLUMN pending_work_email VARCHAR(254) NULL;
