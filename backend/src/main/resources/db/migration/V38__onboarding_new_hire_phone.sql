-- ONB-25: the new hire's mobile number on the packet, so the team can reach them before they join.
ALTER TABLE onboarding_packet ADD COLUMN new_hire_phone VARCHAR(20) NULL AFTER new_hire_email;
