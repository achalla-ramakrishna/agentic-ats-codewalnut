-- PIPE-58: how the hiring team says a step of the hiring flow went, on top of what the app recorded itself. One per step.
CREATE TABLE hiring_step_mark (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    step VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    marked_by VARCHAR(254) NOT NULL,
    marked_by_name VARCHAR(200) NULL,
    marked_at TIMESTAMP(6) NOT NULL,
    UNIQUE KEY uq_hiring_step_mark (application_id, step),
    INDEX ix_hiring_step_mark_step (company_id, step),
    CONSTRAINT fk_hiring_step_mark_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_hiring_step_mark_application FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
