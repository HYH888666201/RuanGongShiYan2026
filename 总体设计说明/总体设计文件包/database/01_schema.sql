-- 首次初始化脚本，不含DROP，不会自动删除已有数据。
USE studytime;
SET time_zone = '+00:00';
CREATE TABLE IF NOT EXISTS class_group (
 id BIGINT PRIMARY KEY, name VARCHAR(80) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS app_user (
 id BIGINT PRIMARY KEY, username VARCHAR(64) NOT NULL UNIQUE,
 password_hash VARCHAR(100) NOT NULL, role VARCHAR(16) NOT NULL,
 display_name VARCHAR(60) NOT NULL, alias VARCHAR(20) UNIQUE,
 alias_sort_key VARCHAR(100), enabled BOOLEAN NOT NULL DEFAULT TRUE,
 CONSTRAINT ck_user_role CHECK (role IN ('STUDENT','TEACHER','ADMIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS student_class (
 student_id BIGINT PRIMARY KEY, class_id BIGINT NOT NULL,
 FOREIGN KEY(student_id) REFERENCES app_user(id), FOREIGN KEY(class_id) REFERENCES class_group(id),
 INDEX idx_student_class(class_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS teacher_class (
 teacher_id BIGINT NOT NULL, class_id BIGINT NOT NULL, PRIMARY KEY(teacher_id,class_id),
 FOREIGN KEY(teacher_id) REFERENCES app_user(id), FOREIGN KEY(class_id) REFERENCES class_group(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS subject (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(60) NOT NULL UNIQUE,
 enabled BOOLEAN NOT NULL DEFAULT TRUE, version INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS study_task (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL, subject_id BIGINT NOT NULL,
 title VARCHAR(100) NOT NULL, planned_duration_ms BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL,
 CHECK(planned_duration_ms BETWEEN 900000 AND 2700000),
 FOREIGN KEY(user_id) REFERENCES app_user(id), FOREIGN KEY(subject_id) REFERENCES subject(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS focus_session (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL, task_id BIGINT NOT NULL,
 subject_id BIGINT NOT NULL, planned_duration_ms BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, started_at DATETIME(3) NOT NULL,
 timer_ended_at DATETIME(3), completed_at DATETIME(3), rating TINYINT,
 rating_submitted_at DATETIME(3), effective_total_ms BIGINT NOT NULL DEFAULT 0,
 pause_count INT NOT NULL DEFAULT 0, pause_total_ms BIGINT NOT NULL DEFAULT 0,
 void_reason VARCHAR(40), badge_date DATE, version INT NOT NULL DEFAULT 0,
 active_user_id BIGINT GENERATED ALWAYS AS
  (CASE WHEN status IN ('RUNNING','PAUSED','WAIT_RATING') THEN user_id ELSE NULL END) STORED,
 UNIQUE KEY uk_active_user(active_user_id),
 CHECK(status IN ('RUNNING','PAUSED','WAIT_RATING','COMPLETED','VOID')),
 CHECK(planned_duration_ms BETWEEN 900000 AND 2700000),
 CHECK(rating IS NULL OR rating BETWEEN 1 AND 5),
 CHECK(status <> 'COMPLETED' OR (rating IS NOT NULL AND rating_submitted_at IS NOT NULL AND timer_ended_at IS NOT NULL)),
 CHECK(effective_total_ms >= 0 AND pause_total_ms >= 0 AND pause_count >= 0),
 FOREIGN KEY(user_id) REFERENCES app_user(id), FOREIGN KEY(task_id) REFERENCES study_task(id),
 FOREIGN KEY(subject_id) REFERENCES subject(id), INDEX idx_focus_owner_status(user_id,status,started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS focus_segment (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, session_id BIGINT NOT NULL, seq INT NOT NULL,
 started_at DATETIME(3) NOT NULL, ended_at DATETIME(3),
 UNIQUE KEY uk_segment(session_id,seq), CHECK(ended_at IS NULL OR ended_at>=started_at),
 FOREIGN KEY(session_id) REFERENCES focus_session(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS pause_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, session_id BIGINT NOT NULL, seq INT NOT NULL,
 started_at DATETIME(3) NOT NULL, ended_at DATETIME(3), trigger_kind VARCHAR(20) NOT NULL,
 event_key VARCHAR(64) NOT NULL,
 UNIQUE KEY uk_pause(session_id,seq), UNIQUE KEY uk_pause_event(session_id,event_key),
 FOREIGN KEY(session_id) REFERENCES focus_session(id), CHECK(ended_at IS NULL OR ended_at>=started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS focus_day_total (
 session_id BIGINT NOT NULL, business_date DATE NOT NULL, user_id BIGINT NOT NULL,
 subject_id BIGINT NOT NULL, effective_ms BIGINT NOT NULL,
 PRIMARY KEY(session_id,business_date), CHECK(effective_ms>=0),
 FOREIGN KEY(session_id) REFERENCES focus_session(id), FOREIGN KEY(user_id) REFERENCES app_user(id),
 FOREIGN KEY(subject_id) REFERENCES subject(id), INDEX idx_day_user_subject(user_id,business_date,subject_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS badge_rule_version (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, consecutive_days INT NOT NULL,
 name VARCHAR(60) NOT NULL, description VARCHAR(255) NOT NULL,
 created_by BIGINT NOT NULL, created_at DATETIME(3) NOT NULL,
 CHECK(consecutive_days>0), FOREIGN KEY(created_by) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS badge_streak (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL,
 first_date DATE NOT NULL, last_date DATE NOT NULL, rule_version_id BIGINT NOT NULL,
 UNIQUE KEY uk_streak_start(user_id,first_date), CHECK(last_date>=first_date),
 FOREIGN KEY(user_id) REFERENCES app_user(id), FOREIGN KEY(rule_version_id) REFERENCES badge_rule_version(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS badge_award (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, streak_id BIGINT NOT NULL UNIQUE,
 user_id BIGINT NOT NULL, rule_version_id BIGINT NOT NULL,
 name_snapshot VARCHAR(60) NOT NULL, description_snapshot VARCHAR(255) NOT NULL,
 days_snapshot INT NOT NULL, awarded_at DATETIME(3) NOT NULL,
 FOREIGN KEY(streak_id) REFERENCES badge_streak(id), FOREIGN KEY(user_id) REFERENCES app_user(id),
 FOREIGN KEY(rule_version_id) REFERENCES badge_rule_version(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS rest_reminder (
 user_id BIGINT NOT NULL, business_date DATE NOT NULL, triggered_at DATETIME(3) NOT NULL,
 popup_shown_at DATETIME(3), PRIMARY KEY(user_id,business_date),
 FOREIGN KEY(user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS idempotency_record (
 user_id BIGINT NOT NULL, operation VARCHAR(40) NOT NULL, request_key VARCHAR(64) NOT NULL,
 request_hash CHAR(64) NOT NULL, response_json JSON NOT NULL, created_at DATETIME(3) NOT NULL,
 PRIMARY KEY(user_id,operation,request_key), FOREIGN KEY(user_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS cloud_job_run (
 job_key VARCHAR(120) PRIMARY KEY, job_type VARCHAR(30) NOT NULL,
 status VARCHAR(20) NOT NULL, started_at DATETIME(3) NOT NULL, finished_at DATETIME(3),
 diagnostic VARCHAR(255), CHECK(status IN ('RUNNING','SUCCEEDED','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS audit_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, actor_id BIGINT,
 action VARCHAR(50) NOT NULL, target_id VARCHAR(64), request_id VARCHAR(64),
 created_at DATETIME(3) NOT NULL, detail JSON,
 FOREIGN KEY(actor_id) REFERENCES app_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
