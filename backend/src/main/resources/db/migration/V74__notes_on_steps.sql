-- PIPE-61: the hiring step a note or a logged contact is about; null: whichever step was under way at the time.
ALTER TABLE application_event ADD COLUMN step VARCHAR(20) NULL;
