ALTER TABLE focus_session ADD subject_id BIGINT;
ALTER TABLE focus_session ADD rating TINYINT;
ALTER TABLE focus_session ADD rating_submitted_at TIMESTAMP;
CREATE TABLE focus_day_total (
    session_id BIGINT NOT NULL,
    business_date DATE NOT NULL,
    user_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    effective_ms BIGINT NOT NULL,
    PRIMARY KEY(session_id, business_date)
);
