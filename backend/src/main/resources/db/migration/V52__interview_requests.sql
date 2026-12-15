-- PIPE-40: a personal interview request. The hiring team picks candidates, interviewers and who schedules; Grove
-- emails the interviewers the profiles and the candidate a link to give time windows; an interviewer or the scheduler
-- picks a time in a window and the Google Meet invite goes out.
CREATE TABLE interview_request (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    token VARCHAR(64) NOT NULL,
    interviewers TEXT NOT NULL,
    scheduler_email VARCHAR(254) NULL,
    title VARCHAR(200) NOT NULL,
    message TEXT NULL,
    duration_minutes INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    windows_json TEXT NULL,
    candidate_note TEXT NULL,
    windows_at TIMESTAMP(6) NULL,
    interview_id BINARY(16) NULL,
    created_by VARCHAR(254) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_interview_request_token UNIQUE (token),
    INDEX ix_interview_request_company (company_id),
    INDEX ix_interview_request_app (application_id),
    CONSTRAINT fk_interview_request_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_interview_request_app FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
