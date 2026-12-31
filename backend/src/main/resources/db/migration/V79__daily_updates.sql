-- PIPE-68: the emails that say where candidates stand, written from the progress of the day and sent once somebody approved them.
-- everyone: a colleague who hears about all candidates; otherwise an agency, which hears about the candidates it sent only.
CREATE TABLE update_recipient (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(254) NOT NULL,
    copy_to VARCHAR(2000) NULL,
    everyone BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL,
    created_by VARCHAR(254) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_update_recipient_company FOREIGN KEY (company_id) REFERENCES company (id)
);

-- One a day for each of them. content: the text and the rows as JSON; candidates by id, so their names and phones are not copied.
CREATE TABLE daily_update (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    recipient_id BINARY(16) NOT NULL,
    update_day DATE NOT NULL,
    content MEDIUMTEXT NOT NULL,
    revision INT NOT NULL,
    saved_by VARCHAR(254) NOT NULL,
    saved_at DATETIME(6) NOT NULL,
    sent_by VARCHAR(254) NULL,
    sent_at DATETIME(6) NULL,
    CONSTRAINT uq_daily_update UNIQUE (recipient_id, update_day),
    CONSTRAINT fk_daily_update_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_daily_update_recipient FOREIGN KEY (recipient_id) REFERENCES update_recipient (id)
);

-- The agency that sent this candidate; empty: they came to us themselves, or nobody said.
ALTER TABLE candidate ADD COLUMN agency_id BINARY(16) NULL,
    ADD CONSTRAINT fk_candidate_agency FOREIGN KEY (agency_id) REFERENCES update_recipient (id);
