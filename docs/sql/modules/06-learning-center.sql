-- 学习中心增量迁移：不修改旧 learning_log / Redis 打卡记录。
USE kaoyan;

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS study_profile (
    user_id INT NOT NULL PRIMARY KEY,
    goal_minutes INT NOT NULL DEFAULT 60,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS study_session (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_id INT NOT NULL,
    source VARCHAR(16) NOT NULL,
    subject VARCHAR(64) NOT NULL DEFAULT '',
    business_id INT NULL,
    owner_token VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    started_ms BIGINT NOT NULL,
    checkpoint_ms BIGINT NOT NULL,
    deadline_ms BIGINT NULL,
    total_seconds BIGINT NOT NULL DEFAULT 0,
    KEY idx_study_session_user (user_id, started_ms),
    KEY idx_study_session_status (status, checkpoint_ms)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS study_segment (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    session_id VARCHAR(36) NOT NULL,
    user_id INT NOT NULL,
    study_date DATE NOT NULL,
    source VARCHAR(16) NOT NULL,
    subject VARCHAR(64) NOT NULL DEFAULT '',
    start_ms BIGINT NOT NULL,
    end_ms BIGINT NOT NULL,
    seconds BIGINT NOT NULL,
    KEY idx_study_segment_user_date (user_id, study_date),
    KEY idx_study_segment_date (study_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS study_outbox (
    event_id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_id INT NOT NULL,
    study_date DATE NOT NULL,
    sent TINYINT NOT NULL DEFAULT 0,
    last_sent_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_study_outbox_pending (sent, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS study_daily (
    user_id INT NOT NULL,
    study_date DATE NOT NULL,
    seconds BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, study_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS study_consumed_event (
    event_id VARCHAR(36) NOT NULL PRIMARY KEY,
    consumed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
