-- ONB-40: resources on an onboarding task: links and videos (YouTube, Loom, Drive…) the person doing it should use,
-- alongside the documents already attached.
ALTER TABLE onboarding_task ADD COLUMN links_json TEXT NULL;
