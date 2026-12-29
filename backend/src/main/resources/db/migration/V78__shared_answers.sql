-- PIPE-64: an answer of Ask AI that somebody shared with colleagues. A copy, so the chat it came from stays private and may be deleted.
-- Only the people in shared_with (a JSON list of emails) and whoever shared it can open it.
CREATE TABLE shared_answer (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    question VARCHAR(2000) NOT NULL,
    answer MEDIUMTEXT NOT NULL,
    shared_by VARCHAR(254) NOT NULL,
    shared_with VARCHAR(6000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_shared_answer_company FOREIGN KEY (company_id) REFERENCES company (id)
);
