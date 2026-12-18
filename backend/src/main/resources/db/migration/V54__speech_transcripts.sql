-- AINT-41: spoken answers transcribed again on the server with Google Speech-to-Text (better with Indian English and
-- technical terms than the browser's speech recognition). Marks which recordings have been, so it's done once.
ALTER TABLE interview_video ADD COLUMN transcript_source VARCHAR(20) NULL;
