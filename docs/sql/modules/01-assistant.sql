USE kaoyan;
CREATE TABLE IF NOT EXISTS assistant_preference (
  id BIGINT NOT NULL AUTO_INCREMENT, user_id INT NOT NULL, mode VARCHAR(32) NOT NULL DEFAULT 'TOP_STUDENT', auto_read TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id), UNIQUE KEY uk_assistant_preference_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS assistant_session (
  id BIGINT NOT NULL AUTO_INCREMENT, user_id INT NOT NULL, mode VARCHAR(32) NOT NULL DEFAULT 'TOP_STUDENT', title VARCHAR(128) NOT NULL, last_message_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id), KEY idx_assistant_session_user_mode_time (user_id, mode, last_message_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 兼容已经执行过旧版脚本的数据库：旧会话统一归入“学霸”模式。
SET @assistant_mode_column_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'assistant_session' AND COLUMN_NAME = 'mode'
);
SET @assistant_add_mode_sql = IF(
  @assistant_mode_column_exists = 0,
  'ALTER TABLE assistant_session ADD COLUMN mode VARCHAR(32) NOT NULL DEFAULT ''TOP_STUDENT'' AFTER user_id',
  'SELECT 1'
);
PREPARE assistant_add_mode_stmt FROM @assistant_add_mode_sql;
EXECUTE assistant_add_mode_stmt;
DEALLOCATE PREPARE assistant_add_mode_stmt;

SET @assistant_mode_index_exists = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'assistant_session'
    AND INDEX_NAME = 'idx_assistant_session_user_mode_time'
);
SET @assistant_add_mode_index_sql = IF(
  @assistant_mode_index_exists = 0,
  'CREATE INDEX idx_assistant_session_user_mode_time ON assistant_session (user_id, mode, last_message_at)',
  'SELECT 1'
);
PREPARE assistant_add_mode_index_stmt FROM @assistant_add_mode_index_sql;
EXECUTE assistant_add_mode_index_stmt;
DEALLOCATE PREPARE assistant_add_mode_index_stmt;
CREATE TABLE IF NOT EXISTS assistant_message (
  id BIGINT NOT NULL AUTO_INCREMENT, session_id BIGINT NOT NULL, role VARCHAR(16) NOT NULL, content TEXT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id), KEY idx_assistant_message_session_time (session_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
