-- 15-minute live AI calls (AINT-29): an AI interview whose questions are asked one at a time by the AI, out loud,
-- with follow-ups to the candidate's answers. RECORDED is the existing fixed-question AI interview.
ALTER TABLE assessment ADD COLUMN format VARCHAR(20) NOT NULL DEFAULT 'RECORDED';

-- One question the AI asked on a call, and the candidate's spoken answer (transcript; the video is in interview_video
-- with question_id = this turn's id).
CREATE TABLE interview_call_turn (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    invite_id BINARY(16) NOT NULL,
    position INT NOT NULL,
    phase VARCHAR(30) NOT NULL,
    question TEXT NOT NULL,
    answer TEXT NULL,
    seconds INT NULL,
    answered_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_call_turn UNIQUE (invite_id, position),
    INDEX ix_call_turn_company (company_id),
    CONSTRAINT fk_call_turn_invite FOREIGN KEY (invite_id) REFERENCES assessment_invite (id) ON DELETE CASCADE,
    CONSTRAINT fk_call_turn_company FOREIGN KEY (company_id) REFERENCES company (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
