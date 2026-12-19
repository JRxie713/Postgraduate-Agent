-- 30 秒超时演示卷：为现有数据库增加可选秒级时长，并写入一套两题演示卷。
-- duration_minutes=1 仅用于兼容旧展示；新代码优先使用 duration_seconds=30。
USE kaoyan;
SET NAMES utf8mb4;

SET @duration_seconds_ddl = (
    SELECT IF(
        COUNT(*) = 0,
        'ALTER TABLE `mock_paper` ADD COLUMN `duration_seconds` INT(11) DEFAULT NULL COMMENT ''可选考试时长（秒），设置后优先于分钟'' AFTER `duration_minutes`',
        'SELECT 1'
    )
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'mock_paper'
      AND COLUMN_NAME = 'duration_seconds'
);
PREPARE duration_seconds_stmt FROM @duration_seconds_ddl;
EXECUTE duration_seconds_stmt;
DEALLOCATE PREPARE duration_seconds_stmt;

INSERT IGNORE INTO `mock_paper`
(`id`, `paper_name`, `exam_subject`, `duration_minutes`, `duration_seconds`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES
(999, '30 秒超时演示卷', '演示', 1, 30, 10,
 '专用超时演示：开考后 30 秒自动交卷，可先作答并观察倒计时、答案锁定与报告生成。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(9901, 999, 1, 'SINGLE',
 '演示题：2 + 2 等于多少？',
 '[{"key":"A","text":"3"},{"key":"B","text":"4"},{"key":"C","text":"5"},{"key":"D","text":"6"}]',
 'B', NULL, 5, '选择 B，演示客观题自动评分。', NOW(), NOW()),
(9902, 999, 2, 'JUDGE',
 '判断：本演示卷将在开考 30 秒后自动交卷。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, 5, '选择正确，演示倒计时结束后的自动结算。', NOW(), NOW());
