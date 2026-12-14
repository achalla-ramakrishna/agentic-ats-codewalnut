-- AINT-32: the 15-minute AI call is now called the "AI Coffee Chat". Rename the ones already made.
UPDATE assessment
SET title = CONCAT('AI Coffee Chat (15 min) — ', SUBSTRING(title, CHAR_LENGTH('AI call (15 min) — ') + 1))
WHERE format = 'CALL' AND title LIKE 'AI call (15 min) — %';
