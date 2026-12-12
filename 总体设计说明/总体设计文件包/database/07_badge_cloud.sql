-- D incremental migration; select the target database before execution.
-- Repeatable, no data reset, requires 01_schema.sql and existing ABC migrations.
SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS cloud_request_nonce (
 service_id VARCHAR(64) NOT NULL, nonce VARCHAR(64) NOT NULL,
 created_at DATETIME(3) NOT NULL, PRIMARY KEY(service_id,nonce),
 INDEX idx_cloud_nonce_created_at(created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE cloud_job_run ADD COLUMN summary_json JSON NULL AFTER diagnostic','SELECT 1') FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='cloud_job_run' AND column_name='summary_json');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE badge_streak ADD COLUMN merged_into_id BIGINT NULL AFTER rule_version_id','SELECT 1') FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='badge_streak' AND column_name='merged_into_id');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE badge_streak ADD INDEX idx_streak_user_last(user_id,last_date)','SELECT 1') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='badge_streak' AND index_name='idx_streak_user_last');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE badge_streak ADD CONSTRAINT fk_badge_streak_merged_into FOREIGN KEY(merged_into_id) REFERENCES badge_streak(id)','SELECT 1') FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND table_name='badge_streak' AND constraint_name='fk_badge_streak_merged_into');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE badge_award ADD INDEX idx_award_user(user_id,awarded_at)','SELECT 1') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='badge_award' AND index_name='idx_award_user');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;

SET @d_ddl=(SELECT IF(COUNT(*)=0,'ALTER TABLE focus_session ADD INDEX idx_focus_completed_badge(status,badge_date)','SELECT 1') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='focus_session' AND index_name='idx_focus_completed_badge');
PREPARE d_stmt FROM @d_ddl;
EXECUTE d_stmt;
DEALLOCATE PREPARE d_stmt;
