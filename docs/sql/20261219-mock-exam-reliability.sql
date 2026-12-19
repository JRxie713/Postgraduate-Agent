-- 独立模考可靠性升级：事务引擎、原子交卷所需约束。
-- 执行前请备份；若唯一索引创建失败，先检查并合并同一考试同一题的重复记录。
USE kaoyan;
SET NAMES utf8mb4;

ALTER TABLE `mock_exam` ENGINE = InnoDB;
ALTER TABLE `user_answer_record` ENGINE = InnoDB;

SET @sql = (
    SELECT IF(
        COUNT(*) = 0,
        'ALTER TABLE `user_answer_record` ADD UNIQUE KEY `UK_mock_exam_question` (`mock_exam_id`, `question_id`)',
        'SELECT 1'
    )
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_answer_record'
      AND INDEX_NAME = 'UK_mock_exam_question'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = (
    SELECT IF(
        COUNT(*) = 0,
        'ALTER TABLE `mock_subjective_grade` ADD UNIQUE KEY `UK_mock_grade_exam_question` (`exam_id`, `question_id`)',
        'SELECT 1'
    )
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'mock_subjective_grade'
      AND INDEX_NAME = 'UK_mock_grade_exam_question'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
