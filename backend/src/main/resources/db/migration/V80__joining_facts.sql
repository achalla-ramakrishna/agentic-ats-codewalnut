-- CAND-13 "Will they join?": what a candidate said about joining us. One row for each person, whichever opening they are in.
-- Free text, as people say it ("30 days, can be bought out"). Pay is shown only to those who may see it.
CREATE TABLE joining_facts (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    candidate_id BINARY(16) NOT NULL,
    available_from VARCHAR(200) NULL,
    notice_period VARCHAR(200) NULL,
    current_pay VARCHAR(200) NULL,
    expected_pay VARCHAR(200) NULL,
    other_offers VARCHAR(500) NULL,
    good_to_know VARCHAR(1000) NULL,
    saved_by VARCHAR(254) NOT NULL,
    saved_at DATETIME(6) NOT NULL,
    CONSTRAINT uq_joining_facts_candidate UNIQUE (candidate_id),
    CONSTRAINT fk_joining_facts_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_joining_facts_candidate FOREIGN KEY (candidate_id) REFERENCES candidate (id)
);
