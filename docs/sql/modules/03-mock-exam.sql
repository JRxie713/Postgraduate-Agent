-- ============================================================================
-- 组员 3：独立模考与主观题 AI 批改
-- 说明：
--   1. 本脚本只新增模考模块自有表，并复用基础脚本中的 mock_exam（模考记录）
--      与 user_answer_record（答题记录），不读取组员 2 的日常练习题表。
--   2. 新表：mock_paper（独立模考试卷）、mock_question_snapshot（题目快照）、
--      mock_subjective_grade（主观题评分结果）。
--   3. 脚本可重复执行：会重建以下三张表并写入演示试卷，生产环境请按需调整。
-- 执行方式：
--   mysql -uroot kaoyan < docs/sql/modules/03-mock-exam.sql
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 模考试卷（独立维护，不依赖日常练习题库）
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `mock_paper`;
CREATE TABLE `mock_paper` (
    `id`               int(11)      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `paper_name`       varchar(200) NOT NULL COMMENT '试卷名称',
    `exam_subject`     varchar(50)  DEFAULT NULL COMMENT '考试科目',
    `duration_minutes` int(11)      NOT NULL DEFAULT 60 COMMENT '考试时长（分钟）',
    `total_score`      double       NOT NULL DEFAULT 100 COMMENT '试卷总分',
    `description`      varchar(500) DEFAULT NULL COMMENT '试卷说明',
    `status`           varchar(20)  NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED/DISABLED',
    `create_time`      datetime     DEFAULT NULL COMMENT '创建时间',
    `update_time`      datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `IDX_mock_paper_subject` (`exam_subject`),
    KEY `IDX_mock_paper_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模考试卷表';

-- ----------------------------------------------------------------------------
-- 模考题目快照：开考后题目内容固化，避免题库变更影响历史报告
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `mock_question_snapshot`;
CREATE TABLE `mock_question_snapshot` (
    `id`               int(11)      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `paper_id`         int(11)      NOT NULL COMMENT '试卷ID',
    `question_no`      int(11)      NOT NULL COMMENT '题号（从1开始）',
    `q_type`           varchar(20)  NOT NULL COMMENT '题型：SINGLE/MULTIPLE/JUDGE/SUBJECTIVE',
    `question_text`    text         NOT NULL COMMENT '题干',
    `options_json`     text         DEFAULT NULL COMMENT '选项JSON数组，如 [{"key":"A","text":"..."}]',
    `reference_answer` varchar(2000) DEFAULT NULL COMMENT '参考答案',
    `keywords`         varchar(1000) DEFAULT NULL COMMENT '主观题评分关键词，英文逗号分隔',
    `score`            double       NOT NULL DEFAULT 0 COMMENT '本题分值',
    `analysis`         varchar(2000) DEFAULT NULL COMMENT '解析',
    `create_time`      datetime     DEFAULT NULL COMMENT '创建时间',
    `update_time`      datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `IDX_mock_snapshot_paper` (`paper_id`),
    KEY `IDX_mock_snapshot_no` (`paper_id`, `question_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模考题目快照表';

-- ----------------------------------------------------------------------------
-- 主观题评分结果：保存文本/图片 OCR 文本、AI 或规则评分、评语与改进建议
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `mock_subjective_grade`;
CREATE TABLE `mock_subjective_grade` (
    `id`           int(11)      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `exam_id`      int(11)      NOT NULL COMMENT '模考记录ID',
    `question_id`  int(11)      NOT NULL COMMENT '题目快照ID',
    `user_id`      int(11)      NOT NULL COMMENT '用户ID',
    `answer_text`  text         DEFAULT NULL COMMENT '学生作答文本（含 OCR 结果）',
    `image_url`    varchar(500) DEFAULT NULL COMMENT '上传图片地址',
    `ocr_text`     text         DEFAULT NULL COMMENT '图片 OCR 提取文本',
    `score`        double       DEFAULT NULL COMMENT '本题得分',
    `max_score`    double       DEFAULT NULL COMMENT '本题满分',
    `ai_comment`   varchar(2000) DEFAULT NULL COMMENT 'AI/规则评语',
    `improvement`  varchar(2000) DEFAULT NULL COMMENT '改进建议',
    `grade_source` varchar(10)  DEFAULT NULL COMMENT '评分来源：AI/RULE',
    `create_time`  datetime     DEFAULT NULL COMMENT '创建时间',
    `update_time`  datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `IDX_mock_grade_exam` (`exam_id`),
    KEY `IDX_mock_grade_question` (`question_id`),
    KEY `IDX_mock_grade_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='主观题评分结果表';

-- ============================================================================
-- 演示数据
-- ============================================================================

-- 试卷一：数学全真模拟（3 道客观题 + 2 道主观题，总分 100）
INSERT INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1001, '2026 考研数学（一）全真模拟卷', '数学', 90, 100,
        '含单选、多选、判断与两道解答题，用于演示完整模考闭环与主观题 AI 批改。', 'ENABLED', NOW(), NOW());

INSERT INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(2001, 1001, 1, 'SINGLE',
 '求极限 lim(x→0) sin(3x) / x 的值。',
 '[{"key":"A","text":"1"},{"key":"B","text":"3"},{"key":"C","text":"1/3"},{"key":"D","text":"0"}]',
 'B', NULL, 10,
 '利用等价无穷小 sin(3x) ~ 3x，因此极限为 3。', NOW(), NOW()),
(2002, 1001, 2, 'MULTIPLE',
 '下列函数中，在 x = 0 处可导的有哪些？（多选）',
 '[{"key":"A","text":"f(x) = |x|"},{"key":"B","text":"f(x) = x^2"},{"key":"C","text":"f(x) = x^(2/3)"},{"key":"D","text":"f(x) = x·sin(1/x)（x≠0），f(0)=0"}]',
 'B,D', NULL, 10,
 '|x| 与 x^(2/3) 在 0 点不可导；x^2 与分段定义的 x·sin(1/x) 在 0 点可导。', NOW(), NOW()),
(2003, 1001, 3, 'JUDGE',
 '判断：若函数在某点连续，则在该点一定可导。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'F', NULL, 10,
 '连续不一定可导，例如 f(x)=|x| 在 x=0 处连续但不可导。', NOW(), NOW()),
(2004, 1001, 4, 'SUBJECTIVE',
 '求极限 lim(x→0) (e^x - 1 - x) / x^2，并说明所使用的等价无穷小或洛必达法则。',
 NULL,
 '原式 = 1/2。因为 e^x = 1 + x + x^2/2 + o(x^2)，所以 e^x - 1 - x ~ x^2/2，极限为 1/2；也可连续使用两次洛必达法则得到相同结果。',
 '洛必达,等价无穷小,e^x,1/2', 35,
 '重点考查泰勒展开或洛必达法则的使用。', NOW(), NOW()),
(2005, 1001, 5, 'SUBJECTIVE',
 '设 f(x) = x^3 - 3x，求其单调区间与极值。',
 NULL,
 'f''(x) = 3x^2 - 3 = 3(x-1)(x+1)。当 x<-1 或 x>1 时 f''(x)>0，函数单调递增；当 -1<x<1 时 f''(x)<0，函数单调递减。极大值 f(-1)=2，极小值 f(1)=-2。',
 '3x^2-3,(-∞,-1),(1,+∞),(-1,1),极大值2,极小值-2', 35,
 '先求导，再由导数符号判断单调性与极值。', NOW(), NOW());

-- 试卷二：英语专项模拟（3 道客观题 + 1 道主观题，总分 50）
INSERT INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1002, '考研英语（一）阅读理解专项模拟', '英语', 45, 50,
        '阅读理解与翻译组合卷，用于演示不同科目、不同时长的试卷列表。', 'ENABLED', NOW(), NOW());

INSERT INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(2101, 1002, 1, 'SINGLE',
 'The word "mitigate" in Paragraph 2 most nearly means ______.',
 '[{"key":"A","text":"aggravate"},{"key":"B","text":"alleviate"},{"key":"C","text":"evaluate"},{"key":"D","text":"imitate"}]',
 'B', NULL, 10,
 'mitigate 意为“减轻、缓和”，与 alleviate 同义。', NOW(), NOW()),
(2102, 1002, 2, 'MULTIPLE',
 'According to the passage, which of the following are causes of the phenomenon? （多选）',
 '[{"key":"A","text":"Rising living costs"},{"key":"B","text":"Improved public transport"},{"key":"C","text":"Limited job opportunities"},{"key":"D","text":"Shorter working hours"}]',
 'A,C', NULL, 10,
 '文中明确提到生活成本上升与就业机会有限是主要原因。', NOW(), NOW()),
(2103, 1002, 3, 'JUDGE',
 '判断：The author holds an optimistic attitude toward the future of the industry.',
 '[{"key":"T","text":"True"},{"key":"F","text":"False"}]',
 'T', NULL, 10,
 '末段作者对未来持乐观态度。', NOW(), NOW()),
(2104, 1002, 4, 'SUBJECTIVE',
 '请将下面句子翻译成中文：The rapid development of artificial intelligence is reshaping the way we learn and work.',
 NULL,
 '人工智能的快速发展正在重塑我们学习和工作的方式。',
 '人工智能,快速发展,重塑,学习,工作方式', 20,
 '翻译题按关键词覆盖度与表达完整度评分。', NOW(), NOW());
