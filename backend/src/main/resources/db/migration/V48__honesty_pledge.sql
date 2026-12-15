-- AINT-38: when the candidate agreed, before an AI interview, Coffee Chat or Tech Interview, to answer honestly in their
-- own words (not read out, no help, no AI tools). An AI interview doesn't start without it.
ALTER TABLE assessment_invite ADD COLUMN honesty_confirmed_at TIMESTAMP(6) NULL;
