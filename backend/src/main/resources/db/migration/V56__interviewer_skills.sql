-- PIPE-44: interviewers are skill-specific. Each interviewer's skills (e.g. Java, Spring Boot, React); interviews are
-- offered to interviewers whose skills match the opening and the candidate, least busy first.
CREATE TABLE interviewer_skill (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    email VARCHAR(254) NOT NULL,
    skills TEXT NOT NULL,
    updated_by VARCHAR(254) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_interviewer_skill UNIQUE (company_id, email),
    CONSTRAINT fk_interviewer_skill_company FOREIGN KEY (company_id) REFERENCES company (id)
);

ALTER TABLE autopilot_setting ADD COLUMN interviewers_per_interview INT NOT NULL DEFAULT 1,
    ADD COLUMN pick_by_skill BOOLEAN NOT NULL DEFAULT TRUE;
