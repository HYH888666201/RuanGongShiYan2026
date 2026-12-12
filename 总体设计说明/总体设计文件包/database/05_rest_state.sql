-- Select the actual business database before running. Non-destructive, repeatable.
SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS rest_state (
 user_id BIGINT NOT NULL PRIMARY KEY,
 started_at DATETIME(3) NOT NULL,
 ends_at DATETIME(3) NOT NULL,
 CONSTRAINT fk_rest_user FOREIGN KEY (user_id) REFERENCES app_user(id),
 CONSTRAINT ck_rest_time CHECK (ends_at >= started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
