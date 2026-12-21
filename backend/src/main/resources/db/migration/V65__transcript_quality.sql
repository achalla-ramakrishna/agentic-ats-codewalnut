-- AINT-42: transcript quality. How sure Google was (0..1), and the transcript as recognised before the AI corrected
-- misheard technical terms (kept so reviewers can compare; null = not corrected).
ALTER TABLE interview_video ADD COLUMN transcript_confidence DOUBLE NULL;
ALTER TABLE interview_video ADD COLUMN transcript_original TEXT NULL;
