-- ONB-26..28: steps and sub-tasks. A task belongs to a step ("Paperwork", "Agentic engineering", ...) shown as a
-- tab; steps are ordered by their first task. A task can have sub-tasks: a checklist, ticked one by one.
-- Templates keep the sub-task titles as a JSON list of strings; packet tasks keep
-- [{"id","title","done","doneBy","doneAt"}].
ALTER TABLE onboarding_template_task
    ADD COLUMN step VARCHAR(60) NULL AFTER position,
    ADD COLUMN subtasks_json TEXT NULL AFTER description;

ALTER TABLE onboarding_task
    ADD COLUMN step VARCHAR(60) NULL AFTER position,
    ADD COLUMN subtasks_json TEXT NULL AFTER description;

-- CodeWalnut's starter template becomes a readiness plan: the new hire is trained before Day 1 (agentic
-- engineering, great PRs, the tech stack, the client's culture, people, domain and architecture), meets a mentor,
-- and knows where to go at the client. Packets already started keep their copy. Skipped if the template was renamed.
SET @cw = UUID_TO_BIN('c0de0a1e-0000-4000-8000-000000000001');
SET @tpl = (SELECT id FROM onboarding_template WHERE company_id = @cw AND name = 'CodeWalnut engineer (India)' LIMIT 1);
SET @training = (SELECT id FROM onboarding_task_type WHERE company_id = @cw AND name = 'Training' LIMIT 1);
SET @team = (SELECT id FROM onboarding_task_type WHERE company_id = @cw AND name = 'Team' LIMIT 1);
SET @client = (SELECT id FROM onboarding_task_type WHERE company_id = @cw AND name = 'Client' LIMIT 1);

UPDATE onboarding_template_task SET step = 'Paperwork', updated_at = NOW(6)
WHERE template_id = @tpl AND category IN ('PAPERWORK', 'PAYROLL', 'INSURANCE');

UPDATE onboarding_template_task SET step = 'Laptop, ID and access', position = position + 20, updated_at = NOW(6)
WHERE template_id = @tpl AND category IN ('IT_EQUIPMENT', 'ACCESS');

UPDATE onboarding_template_task
SET step = 'Your mentor', title = 'Assign a CodeWalnut mentor', position = 21, due_offset_days = -10,
    description = 'Pick a senior engineer, ideally from the same client, to guide the new hire before and after Day 1.',
    subtasks_json = JSON_ARRAY('Choose the mentor', 'Share the new hire''s profile with the mentor',
                               'Book an introduction call before Day 1'),
    updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'Assign a buddy';

UPDATE onboarding_template_task SET step = 'Day 1', position = 91, updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'Day-1 welcome and induction';

UPDATE onboarding_template_task
SET step = 'Agentic engineering', position = 41, done_by = 'NEW_HIRE', default_assignee_id = NULL,
    due_offset_days = -5,
    description = 'How CodeWalnut builds software with coding agents. Your mentor answers questions.',
    subtasks_json = JSON_ARRAY('Install Claude Code and sign in with your CodeWalnut seat',
                               'Read how CLAUDE.md and AGENTS.md guide an agent in a repo',
                               'Use plan mode to plan a small change before writing code',
                               'Review agent output: run the tests, read every line, own the result',
                               'Finish the practice exercise and show it to your mentor'),
    updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'Agentic engineering practices';

UPDATE onboarding_template_task
SET step = 'Great pull requests', position = 51, done_by = 'NEW_HIRE', default_assignee_id = NULL,
    due_offset_days = -4,
    description = 'Raise pull requests reviewers can merge quickly, following CodeWalnut''s standards.',
    subtasks_json = JSON_ARRAY('Read the PR standards: small, one purpose, tests included',
                               'Write commits as Conventional Commits',
                               'Write a description: why, what changed, how it was tested, screenshots',
                               'Raise a practice PR on the training repo',
                               'Respond to review comments and get it approved'),
    updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'How to raise a great PR';

UPDATE onboarding_template_task
SET step = 'Client and domain', position = 71, due_offset_days = -7,
    description = 'Arrange the client sessions the new hire needs before Day 1.',
    subtasks_json = JSON_ARRAY('Book the client induction', 'Book domain training with the client team',
                               'Introduce the new hire to the client stakeholders',
                               'Book the architecture walkthrough with the tech lead'),
    updated_at = NOW(6)
WHERE template_id = @tpl AND title = 'Client and project onboarding';

INSERT INTO onboarding_template_task
    (id, company_id, template_id, position, step, title, description, subtasks_json, category, type_id,
     default_assignee_id, due_offset_days, done_by, created_at, updated_at)
SELECT UUID_TO_BIN(UUID()), @cw, @tpl, d.pos, d.step, d.title, d.description, d.subtasks, d.category, d.type_id,
       NULL, d.offset_days, 'NEW_HIRE', NOW(6), NOW(6)
FROM (
    SELECT 22 AS pos, 'Your mentor' AS step, 'Meet your mentor' AS title,
           'Your mentor is a CodeWalnut engineer who has been where you are going. Ask them anything.' AS description,
           JSON_ARRAY('Have the introduction call', 'Agree how and when you will check in',
                      'Ask what surprised them most at the client') AS subtasks,
           'TEAM' AS category, @team AS type_id, -7 AS offset_days
    UNION ALL
    SELECT 92, 'Day 1', 'Day 1 at the client: where to go',
           'Where to report on Day 1, who meets you, and how you get the client laptop and ID card.',
           JSON_ARRAY('Note the office address and reporting time', 'Know who meets you at reception',
                      'Collect the client laptop', 'Collect your client ID card',
                      'Sign in to the client accounts'),
           'TEAM', @team, 0
    UNION ALL
    SELECT 61, 'Tech stack', 'Ramp up on the tech stack',
           'The technologies the project uses, at the depth you need for your first tickets.',
           JSON_ARRAY('Front end: the framework, state and how the UI is tested',
                      'Back end: the framework, the API style and how services are tested',
                      'Database: the data model and how data is read and written',
                      'Build, CI and deployment: how code reaches production'),
           'TRAINING', @training, -3
    UNION ALL
    SELECT 72, 'Client and domain', 'Client culture and ways of working',
           'How the client works, so you fit in from Day 1.',
           JSON_ARRAY('Working hours, time zones and meeting etiquette',
                      'Delivery process: sprints, ceremonies, the ticket workflow and definition of done',
                      'Code review, branching and release rules', 'Security and compliance rules to follow'),
           'TRAINING', @training, -3
    UNION ALL
    SELECT 73, 'Client and domain', 'Stakeholder map',
           'Who is who at the client and in the team, and what each person cares about.',
           JSON_ARRAY('Sponsor and account manager', 'Product owner and business analysts',
                      'Tech lead and fellow engineers', 'QA, DevOps and support contacts',
                      'Note who to go to for what'),
           'TRAINING', @training, -2
    UNION ALL
    SELECT 74, 'Client and domain', 'Domain training',
           'The client''s business: the words they use, the main journeys and why the product matters.',
           JSON_ARRAY('Learn the glossary of domain terms', 'Walk through the main business journeys',
                      'Watch the recorded domain sessions', 'Explain the domain back to your mentor in 10 minutes'),
           'TRAINING', @training, -2
    UNION ALL
    SELECT 81, 'Architecture', 'Project architecture walkthrough',
           'How the system is built: services, data and integrations.',
           JSON_ARRAY('Read the system context and container diagrams',
                      'Trace one request end to end through the services',
                      'Know where the data lives and who owns it', 'List the integrations and environments'),
           'TRAINING', @training, -1
    UNION ALL
    SELECT 82, 'Architecture', 'Set up and run the project',
           'Get the code running on your laptop and pick up your first ticket.',
           JSON_ARRAY('Clone the repositories and run the project locally', 'Run the tests',
                      'Read the open tickets with your mentor', 'Pick a first small ticket'),
           'TRAINING', @training, 2
) d
WHERE @tpl IS NOT NULL;

-- Positions back to 1..n, in the new order.
SET @n = 0;
UPDATE onboarding_template_task SET position = (@n := @n + 1) WHERE template_id = @tpl ORDER BY position, title;

-- Tasks in packets already started get the step of the template task they were copied from.
UPDATE onboarding_task t
JOIN onboarding_packet p ON p.id = t.packet_id
JOIN onboarding_template_task tt ON tt.template_id = p.template_id AND tt.title = t.title
SET t.step = tt.step
WHERE t.step IS NULL AND tt.step IS NOT NULL;
UPDATE onboarding_task t
JOIN onboarding_packet p ON p.id = t.packet_id
JOIN onboarding_template_task tt ON tt.template_id = p.template_id AND tt.title = 'Assign a CodeWalnut mentor'
SET t.step = 'Your mentor'
WHERE t.step IS NULL AND t.title = 'Assign a buddy';
