-- AINT-35: the AI Coffee Chat and AI Tech Interview record video (camera and microphone), like the AI interview.
UPDATE assessment
SET description = REPLACE(REPLACE(description, 'laptop with a microphone', 'laptop with a camera and microphone'),
                          'Only your voice is recorded.', 'Each question is shown on screen and read aloud; your answers are recorded on video.')
WHERE format IN ('CALL', 'TECH_CALL');
