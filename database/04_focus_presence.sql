-- T05 migration. Run after 01_schema.sql, with the application's database selected.
-- Existing rows may retain NULL until their next confirmed activity.
SET @focus_presence_ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE focus_session ADD COLUMN last_seen_at DATETIME(3) NULL',
        'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'focus_session'
      AND column_name = 'last_seen_at'
);
PREPARE focus_presence_stmt FROM @focus_presence_ddl;
EXECUTE focus_presence_stmt;
DEALLOCATE PREPARE focus_presence_stmt;
