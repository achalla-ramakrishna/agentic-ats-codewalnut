-- ONB-42: when the task's current owner was given it, so the Onboarding Autopilot can follow up a day later.
ALTER TABLE onboarding_task ADD COLUMN assigned_at TIMESTAMP(6) NULL;
ALTER TABLE onboarding_autopilot ADD COLUMN follow_up_days INT NOT NULL DEFAULT 1;
