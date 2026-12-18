-- PIPE-46: after the personal interview, the Autopilot emails an evaluation sheet (every stage's result) to the chosen
-- people, and when the interviewers recommend hiring, also to those who take it forward (e.g. HR and the final round).
ALTER TABLE autopilot_setting ADD COLUMN evaluation_to TEXT NULL, ADD COLUMN hire_to TEXT NULL;
