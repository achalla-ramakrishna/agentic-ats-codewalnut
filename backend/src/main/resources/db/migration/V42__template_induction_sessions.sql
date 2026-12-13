-- ONB-36 (ADR-0045): a template's induction task sets up each session: what it covers and the materials every new
-- hire gets. [{"title","description","files":[...]}]; older templates keep the titles in subtasks_json.
ALTER TABLE onboarding_template_task ADD COLUMN sessions_json MEDIUMTEXT NULL AFTER subtasks_json;

-- CodeWalnut's starter template: the training moves under the Induction program task, one session each, instead of
-- separate steps. The self-study tasks become what each session covers. A task to create the company email ID is
-- added for HR or IT to own. Packets already started keep their copy. Skipped if the template was renamed.
SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');
SET @tpl = (SELECT id FROM onboarding_template WHERE company_id = @cw AND name = 'CodeWalnut engineer (India)' LIMIT 1);
SET @access = (SELECT id FROM onboarding_task_type WHERE company_id = @cw AND name = 'IT access' LIMIT 1);

UPDATE onboarding_template_task
SET subtasks_json = JSON_ARRAY('Agentic engineering', 'Great pull requests', 'Tech stack training', 'Client induction',
                               'Domain training', 'Project architecture'),
    sessions_json = JSON_ARRAY(
        JSON_OBJECT('title', 'Agentic engineering', 'files', JSON_ARRAY(), 'description',
            'How CodeWalnut builds software with coding agents: installing Claude Code, how CLAUDE.md and AGENTS.md guide an agent, planning a change in plan mode, and reviewing agent output: run the tests, read every line, own the result.'),
        JSON_OBJECT('title', 'Great pull requests', 'files', JSON_ARRAY(), 'description',
            'Raising pull requests reviewers can merge quickly: small and single-purpose, Conventional Commits, a description that says why, what changed and how it was tested, and answering review comments. Ends with a practice PR on the training repo.'),
        JSON_OBJECT('title', 'Tech stack training', 'files', JSON_ARRAY(), 'description',
            'The project''s stack at the depth needed for the first tickets: the front end (framework, state, UI tests), the back end (framework, API style, service tests), the database and data model, and build, CI and deployment.'),
        JSON_OBJECT('title', 'Client induction', 'files', JSON_ARRAY(), 'description',
            'How the client works and who is who: working hours, time zones and meetings; sprints, the ticket workflow and definition of done; review, branching, release and security rules; and the stakeholder map: sponsor, product owner, tech lead, QA, DevOps and who to go to for what.'),
        JSON_OBJECT('title', 'Domain training', 'files', JSON_ARRAY(), 'description',
            'The client''s business: the glossary of domain terms, the main users and business journeys, and why the product matters. Ends with explaining the domain back to your mentor in 10 minutes.'),
        JSON_OBJECT('title', 'Project architecture', 'files', JSON_ARRAY(), 'description',
            'How the system is built: the system context and container diagrams, one request traced end to end through the services, where the data lives and who owns it, and the integrations and environments.')),
    updated_at = NOW(6)
WHERE template_id = @tpl AND induction = TRUE;

-- The separate self-study and booking tasks are now sessions of the induction.
DELETE FROM onboarding_template_task
WHERE template_id = @tpl AND induction = FALSE
  AND title IN ('Agentic engineering practices', 'How to raise a great PR', 'Ramp up on the tech stack',
                'Client culture and ways of working', 'Stakeholder map', 'Domain training',
                'Project architecture walkthrough', 'Client and project onboarding');

-- Getting the project running is a first-week task.
UPDATE onboarding_template_task SET step = 'Day 1', position = 5000, updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'Set up and run the project';

-- The company email ID, before the other accounts. Its owner is chosen in the template (e.g. whoever runs IT or HR).
UPDATE onboarding_template_task SET position = position * 2 WHERE template_id = @tpl;
SET @before = (SELECT MIN(position) FROM onboarding_template_task WHERE template_id = @tpl AND step = 'Laptop, ID and access');
INSERT INTO onboarding_template_task
    (id, company_id, template_id, position, step, title, description, subtasks_json, induction, category, type_id,
     default_assignee_id, due_offset_days, done_by, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, COALESCE(@before, 999) - 1, 'Laptop, ID and access',
       'Create the company email ID',
       'Create the new hire''s CodeWalnut email ID so they can join the induction sessions and sign in to everything else.',
       JSON_ARRAY('Create the Google Workspace account', 'Add them to the team groups and calendars',
                  'Send the sign-in details to their personal email'),
       FALSE, 'ACCESS', @access, NULL, -10, 'STAFF', NOW(6), NOW(6)
FROM DUAL
WHERE @tpl IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM onboarding_template_task WHERE template_id = @tpl AND title = 'Create the company email ID');

-- Positions back to 1..n, in the new order.
SET @n = 0;
UPDATE onboarding_template_task SET position = (@n := @n + 1) WHERE template_id = @tpl ORDER BY position, title;
