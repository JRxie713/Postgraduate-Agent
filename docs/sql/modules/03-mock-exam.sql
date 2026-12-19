-- ============================================================================
-- 组员 3：独立模考与主观题 AI 批改
-- 说明：
--   1. 本脚本只新增模考模块自有表，并复用基础脚本中的 mock_exam（模考记录）
--      与 user_answer_record（答题记录），不读取组员 2 的日常练习题表。
--   2. 新表：mock_paper（独立模考试卷）、mock_question_snapshot（题目快照）、
--      mock_subjective_grade（主观题评分结果）。
--   3. 脚本可重复执行：表不存在时自动创建，种子数据使用 INSERT IGNORE，
--      不会清空已有模考、答题与主观题评分记录。
-- 执行方式：
--   mysql -uroot kaoyan < docs/sql/modules/03-mock-exam.sql
use kaoyan;
SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 模考试卷（独立维护，不依赖日常练习题库）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `mock_paper` (
    `id`               int(11)      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `paper_name`       varchar(200) NOT NULL COMMENT '试卷名称',
    `exam_subject`     varchar(50)  DEFAULT NULL COMMENT '考试科目',
    `duration_minutes` int(11)      NOT NULL DEFAULT 60 COMMENT '考试时长（分钟）',
    `duration_seconds` int(11)      DEFAULT NULL COMMENT '可选考试时长（秒），设置后优先于分钟',
    `total_score`      double       NOT NULL DEFAULT 100 COMMENT '试卷总分',
    `description`      varchar(500) DEFAULT NULL COMMENT '试卷说明',
    `status`           varchar(20)  NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED/DISABLED',
    `create_time`      datetime     DEFAULT NULL COMMENT '创建时间',
    `update_time`      datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `IDX_mock_paper_subject` (`exam_subject`),
    KEY `IDX_mock_paper_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模考试卷表';

-- 已存在的数据库补充可选秒级时长；新库由上方 CREATE TABLE 直接包含该列。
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

-- ----------------------------------------------------------------------------
-- 模考题目快照：开考后题目内容固化，避免题库变更影响历史报告
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `mock_question_snapshot` (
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
CREATE TABLE IF NOT EXISTS `mock_subjective_grade` (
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
    UNIQUE KEY `UK_mock_grade_exam_question` (`exam_id`, `question_id`),
    KEY `IDX_mock_grade_question` (`question_id`),
    KEY `IDX_mock_grade_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='主观题评分结果表';

-- ============================================================================
-- 演示数据
-- ============================================================================

-- 试卷一：数学全真模拟（3 道客观题 + 2 道主观题，总分 100）
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1001, '2026 考研数学（一）全真模拟卷', '数学', 90, 100,
        '含单选、多选、判断与两道解答题，用于演示完整模考闭环与主观题 AI 批改。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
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
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1002, '考研英语（一）阅读理解专项模拟', '英语', 45, 50,
        '阅读理解与翻译组合卷，用于演示不同科目、不同时长的试卷列表。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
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

-- ============================================================================
-- 扩充演示试卷：数学二 / 英语二 / 政治 / 计算机数据结构
-- ============================================================================

-- 试卷三：数学（二）模拟卷（4 道客观题 + 2 道主观题，总分 100）
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1003, '2026 考研数学（二）基础模拟卷', '数学', 90, 100,
        '覆盖极限、导数、积分与微分方程，适合基础阶段自测。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(3001, 1003, 1, 'SINGLE',
 '求极限 lim(x→∞) (1 + 2/x)^x 的值。',
 '[{"key":"A","text":"e"},{"key":"B","text":"e^2"},{"key":"C","text":"1"},{"key":"D","text":"2"}]',
 'B', NULL, 10,
 '重要极限 (1 + a/x)^x → e^a，故结果为 e^2。', NOW(), NOW()),
(3002, 1003, 2, 'SINGLE',
 '曲线 y = x^2 在点 x = 1 处的切线斜率为多少？',
 '[{"key":"A","text":"1"},{"key":"B","text":"2"},{"key":"C","text":"3"},{"key":"D","text":"4"}]',
 'B', NULL, 10,
 '导数为 2x，代入 x = 1 得斜率 2。', NOW(), NOW()),
(3003, 1003, 3, 'MULTIPLE',
 '当 x→0 时，下列哪些是无穷小量？（多选）',
 '[{"key":"A","text":"sin x"},{"key":"B","text":"x^2"},{"key":"C","text":"cos x"},{"key":"D","text":"e^x - 1"}]',
 'A,B,D', NULL, 10,
 'cos x 在 x→0 时趋于 1，不是无穷小量，其余三项均趋于 0。', NOW(), NOW()),
(3004, 1003, 4, 'JUDGE',
 '判断：若函数在区间内导数恒大于 0，则函数在该区间单调递增。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, 10,
 '由拉格朗日中值定理可知导数恒正则函数严格单调递增。', NOW(), NOW()),
(3005, 1003, 5, 'SUBJECTIVE',
 '计算定积分 ∫(0→1) x·e^x dx，要求写出分部积分过程。',
 NULL,
 '使用分部积分：∫ x·e^x dx = (x-1)e^x + C，代入上下限得 0 - (-1) = 1。',
 '分部积分,(x-1)e^x,1', 30,
 '重点考查分部积分公式与牛顿-莱布尼茨公式。', NOW(), NOW()),
(3006, 1003, 6, 'SUBJECTIVE',
 '求微分方程 y′ = 2x 满足初始条件 y(0) = 1 的特解。',
 NULL,
 '两边积分得通解 y = x^2 + C，代入 y(0) = 1 得 C = 1，故特解为 y = x^2 + 1。',
 'x^2+C,y(0)=1,x^2+1', 30,
 '可分离变量方程，先求通解再代入初值。', NOW(), NOW());

-- 试卷四：英语（二）模拟卷（3 道客观题 + 1 道主观题，总分 50）
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1004, '2026 考研英语（二）语法与翻译专项', '英语', 45, 50,
        '语法单选、判断与中译英翻译，主观题支持 AI 批改。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(3101, 1004, 1, 'SINGLE',
 'He is looking forward ___ the coming holiday.',
 '[{"key":"A","text":"to"},{"key":"B","text":"for"},{"key":"C","text":"at"},{"key":"D","text":"with"}]',
 'A', NULL, 10,
 'look forward to 为固定搭配，to 是介词。', NOW(), NOW()),
(3102, 1004, 2, 'SINGLE',
 'Neither of the answers ___ correct.',
 '[{"key":"A","text":"is"},{"key":"B","text":"are"},{"key":"C","text":"be"},{"key":"D","text":"were"}]',
 'A', NULL, 10,
 'neither of + 复数名词作主语时，谓语动词通常用单数。', NOW(), NOW()),
(3103, 1004, 3, 'JUDGE',
 '判断：The word "approximately" has the same meaning as "about".',
 '[{"key":"T","text":"True"},{"key":"F","text":"False"}]',
 'T', NULL, 10,
 'approximately 意为大约、近似，与 about 同义。', NOW(), NOW()),
(3104, 1004, 4, 'SUBJECTIVE',
 '请将下面句子翻译成中文：With the development of technology, online learning has become an important way for students to acquire knowledge.',
 NULL,
 '随着科技的发展，在线学习已经成为学生获取知识的重要途径。',
 '随着,科技,在线学习,获取知识,重要', 20,
 '注意 with 短语的伴随含义与现在完成时的译法。', NOW(), NOW());

-- 试卷五：思想政治理论模拟卷（6 道客观题 + 2 道主观题，总分 100）
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1005, '2026 考研思想政治理论模拟卷', '政治', 60, 100,
        '马原与思修核心考点，含单选、多选、判断与两道简答题。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(3201, 1005, 1, 'SINGLE',
 '马克思主义哲学的直接理论来源是？',
 '[{"key":"A","text":"德国古典哲学"},{"key":"B","text":"英国古典政治经济学"},{"key":"C","text":"英法空想社会主义"},{"key":"D","text":"古希腊哲学"}]',
 'A', NULL, 10,
 '马克思主义哲学直接继承并改造了德国古典哲学，尤其是黑格尔辩证法与费尔巴哈唯物主义。', NOW(), NOW()),
(3202, 1005, 2, 'SINGLE',
 '物质的唯一特性是？',
 '[{"key":"A","text":"客观实在性"},{"key":"B","text":"运动"},{"key":"C","text":"可知性"},{"key":"D","text":"多样性"}]',
 'A', NULL, 10,
 '列宁指出物质的唯一特性是客观实在性，运动是物质的根本属性。', NOW(), NOW()),
(3203, 1005, 3, 'MULTIPLE',
 '实践的基本形式包括哪些？（多选）',
 '[{"key":"A","text":"物质生产实践"},{"key":"B","text":"社会政治实践"},{"key":"C","text":"科学文化实践"},{"key":"D","text":"纯粹主观想象"}]',
 'A,B,C', NULL, 10,
 '实践的三种基本形式为物质生产实践、社会政治实践和科学文化实践。', NOW(), NOW()),
(3204, 1005, 4, 'MULTIPLE',
 '下列属于唯物辩证法基本规律的有哪些？（多选）',
 '[{"key":"A","text":"对立统一规律"},{"key":"B","text":"质量互变规律"},{"key":"C","text":"否定之否定规律"},{"key":"D","text":"能量守恒定律"}]',
 'A,B,C', NULL, 10,
 '唯物辩证法三大规律为对立统一、质量互变、否定之否定；能量守恒属于自然科学定律。', NOW(), NOW()),
(3205, 1005, 5, 'JUDGE',
 '判断：社会存在决定社会意识。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, 10,
 '历史唯物主义的基本原理：社会存在决定社会意识，社会意识具有相对独立性并反作用于社会存在。', NOW(), NOW()),
(3206, 1005, 6, 'JUDGE',
 '判断：真理是有用的，因此有用的就是真理。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'F', NULL, 10,
 '后半句是实用主义真理观，把有用性当作真理标准，否定了真理的客观性。', NOW(), NOW()),
(3207, 1005, 7, 'SUBJECTIVE',
 '简述实践与认识的辩证关系。',
 NULL,
 '实践是认识的基础：实践是认识的来源、发展的动力、目的和检验认识真理性的唯一标准；认识对实践具有能动的反作用，正确的认识能够指导实践取得成功。',
 '实践是认识的基础,来源,动力,检验标准,反作用', 20,
 '按基础作用与反作用两个层面作答。', NOW(), NOW()),
(3208, 1005, 8, 'SUBJECTIVE',
 '简述社会主义核心价值观三个层面的基本内容。',
 NULL,
 '国家层面：富强、民主、文明、和谐；社会层面：自由、平等、公正、法治；公民个人层面：爱国、敬业、诚信、友善。',
 '富强,民主,文明,和谐,自由,平等,公正,法治,爱国,敬业,诚信,友善', 20,
 '按国家、社会、公民三个层面完整作答。', NOW(), NOW());

-- 试卷六：计算机数据结构专项（3 道客观题 + 1 道主观题，总分 50）
INSERT IGNORE INTO `mock_paper` (`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
VALUES (1006, '计算机学科基础：数据结构专项卷', '计算机', 45, 50,
        '栈、队列、查找与排序核心概念，适合专业课自测。', 'ENABLED', NOW(), NOW());

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
VALUES
(3301, 1006, 1, 'SINGLE',
 '栈这种数据结构的操作特点是？',
 '[{"key":"A","text":"先进先出"},{"key":"B","text":"后进先出"},{"key":"C","text":"随机存取"},{"key":"D","text":"只能插入不能删除"}]',
 'B', NULL, 10,
 '栈只允许在栈顶进行插入和删除，遵循后进先出（LIFO）原则。', NOW(), NOW()),
(3302, 1006, 2, 'SINGLE',
 '在有序表上进行二分查找，其时间复杂度为？',
 '[{"key":"A","text":"O(n)"},{"key":"B","text":"O(log n)"},{"key":"C","text":"O(n^2)"},{"key":"D","text":"O(1)"}]',
 'B', NULL, 10,
 '每次比较将查找区间减半，故时间复杂度为 O(log n)。', NOW(), NOW()),
(3303, 1006, 3, 'JUDGE',
 '判断：队列是一种先进先出的线性表。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, 10,
 '队列在队尾插入、队头删除，遵循先进先出（FIFO）原则。', NOW(), NOW()),
(3304, 1006, 4, 'SUBJECTIVE',
 '简述快速排序的基本思想，并给出其平均时间复杂度。',
 NULL,
 '快速排序通过一趟划分选定基准元素，将小于基准的元素放在左侧、大于基准的放在右侧，再对左右两个子区间递归排序；平均时间复杂度为 O(n log n)，最坏情况为 O(n^2)。',
 '基准,分区,递归,O(n log n)', 20,
 '按基准选择、分区、递归三个要点作答。', NOW(), NOW());

-- 30 秒超时演示卷：2 道客观题，便于快速演示自动交卷。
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

-- ============================================================================
-- 批量扩充试卷：新增 54 套，每套 6 道客观题 + 2 道主观题，总分 100
-- 数学 14 套、英语 14 套、政治 13 套、计算机 13 套；题目从学科题库轮转组合。
-- 临时表只在当前连接有效，正式数据均使用 INSERT IGNORE，可安全重复执行。
-- ============================================================================

DROP TEMPORARY TABLE IF EXISTS `tmp_mock_paper_seed`;
CREATE TEMPORARY TABLE `tmp_mock_paper_seed` (
    `paper_id`     int(11)     NOT NULL PRIMARY KEY,
    `seq`          int(11)     NOT NULL,
    `exam_subject` varchar(50) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO `tmp_mock_paper_seed` (`paper_id`, `seq`, `exam_subject`) VALUES
(1101, 1, '数学'), (1102, 2, '数学'), (1103, 3, '数学'), (1104, 4, '数学'),
(1105, 5, '数学'), (1106, 6, '数学'), (1107, 7, '数学'), (1108, 8, '数学'),
(1109, 9, '数学'), (1110, 10, '数学'), (1111, 11, '数学'), (1112, 12, '数学'),
(1113, 13, '数学'), (1114, 14, '数学'),
(1121, 1, '英语'), (1122, 2, '英语'), (1123, 3, '英语'), (1124, 4, '英语'),
(1125, 5, '英语'), (1126, 6, '英语'), (1127, 7, '英语'), (1128, 8, '英语'),
(1129, 9, '英语'), (1130, 10, '英语'), (1131, 11, '英语'), (1132, 12, '英语'),
(1133, 13, '英语'), (1134, 14, '英语'),
(1141, 1, '政治'), (1142, 2, '政治'), (1143, 3, '政治'), (1144, 4, '政治'),
(1145, 5, '政治'), (1146, 6, '政治'), (1147, 7, '政治'), (1148, 8, '政治'),
(1149, 9, '政治'), (1150, 10, '政治'), (1151, 11, '政治'), (1152, 12, '政治'),
(1153, 13, '政治'),
(1161, 1, '计算机'), (1162, 2, '计算机'), (1163, 3, '计算机'), (1164, 4, '计算机'),
(1165, 5, '计算机'), (1166, 6, '计算机'), (1167, 7, '计算机'), (1168, 8, '计算机'),
(1169, 9, '计算机'), (1170, 10, '计算机'), (1171, 11, '计算机'), (1172, 12, '计算机'),
(1173, 13, '计算机');

INSERT IGNORE INTO `mock_paper`
(`id`, `paper_name`, `exam_subject`, `duration_minutes`, `total_score`, `description`, `status`, `create_time`, `update_time`)
SELECT
    `paper_id`,
    CONCAT('2027 考研', `exam_subject`,
           CASE WHEN `seq` <= 5 THEN '基础巩固'
                WHEN `seq` <= 10 THEN '强化提升'
                ELSE '冲刺预测' END,
           '模拟卷 ', LPAD(`seq`, 2, '0')),
    `exam_subject`,
    CASE `exam_subject` WHEN '英语' THEN 75 WHEN '政治' THEN 60 ELSE 90 END,
    100,
    CONCAT('覆盖', `exam_subject`, '核心考点，含 6 道客观题与 2 道主观题，支持自动评分与主观题智能批改。'),
    'ENABLED', NOW(), NOW()
FROM `tmp_mock_paper_seed`;

DROP TEMPORARY TABLE IF EXISTS `tmp_mock_question_bank`;
CREATE TEMPORARY TABLE `tmp_mock_question_bank` (
    `bank_id`          int(11)       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    `exam_subject`     varchar(50)   NOT NULL,
    `pool_no`          int(11)       NOT NULL,
    `q_kind`           varchar(20)   NOT NULL,
    `q_type`           varchar(20)   NOT NULL,
    `question_text`    text          NOT NULL,
    `options_json`     text          DEFAULT NULL,
    `reference_answer` varchar(2000) DEFAULT NULL,
    `keywords`         varchar(1000) DEFAULT NULL,
    `analysis`         varchar(2000) DEFAULT NULL,
    KEY `IDX_tmp_mock_bank` (`exam_subject`, `q_kind`, `pool_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 数学题库：12 道客观题 + 6 道主观题
INSERT INTO `tmp_mock_question_bank`
(`exam_subject`, `pool_no`, `q_kind`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `analysis`) VALUES
('数学', 1, 'OBJECTIVE', 'SINGLE', '求极限 lim(x→0) sin(5x) / x 的值。',
 '[{"key":"A","text":"1"},{"key":"B","text":"5"},{"key":"C","text":"1/5"},{"key":"D","text":"0"}]',
 'B', NULL, '由 sin(5x) ~ 5x 可得极限为 5。'),
('数学', 2, 'OBJECTIVE', 'SINGLE', '函数 f(x) = x^3 在 x = 2 处的导数为多少？',
 '[{"key":"A","text":"6"},{"key":"B","text":"8"},{"key":"C","text":"12"},{"key":"D","text":"16"}]',
 'C', NULL, 'f′(x)=3x^2，代入 x=2 得 12。'),
('数学', 3, 'OBJECTIVE', 'MULTIPLE', '当 x→0 时，下列等价无穷小关系正确的有哪些？（多选）',
 '[{"key":"A","text":"sin x ~ x"},{"key":"B","text":"tan x ~ x"},{"key":"C","text":"1-cos x ~ x"},{"key":"D","text":"e^x-1 ~ x"}]',
 'A,B,D', NULL, '1-cos x ~ x^2/2，而不是 x；其余均正确。'),
('数学', 4, 'OBJECTIVE', 'JUDGE', '判断：闭区间上的连续函数一定有界。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '闭区间上的连续函数具有有界性，并能取得最大值和最小值。'),
('数学', 5, 'OBJECTIVE', 'SINGLE', '定积分 ∫(0→1) 2x dx 的值为多少？',
 '[{"key":"A","text":"0"},{"key":"B","text":"1"},{"key":"C","text":"2"},{"key":"D","text":"1/2"}]',
 'B', NULL, '原函数为 x^2，代入上下限得 1。'),
('数学', 6, 'OBJECTIVE', 'SINGLE', '二阶矩阵 [[1,2],[3,4]] 的行列式为多少？',
 '[{"key":"A","text":"-2"},{"key":"B","text":"2"},{"key":"C","text":"10"},{"key":"D","text":"-10"}]',
 'A', NULL, '行列式为 1×4-2×3=-2。'),
('数学', 7, 'OBJECTIVE', 'MULTIPLE', '对角矩阵 diag(2,3) 的特征值包括哪些？（多选）',
 '[{"key":"A","text":"2"},{"key":"B","text":"3"},{"key":"C","text":"5"},{"key":"D","text":"6"}]',
 'A,B', NULL, '对角矩阵的特征值就是主对角线元素 2 和 3。'),
('数学', 8, 'OBJECTIVE', 'JUDGE', '判断：若级数 ∑aₙ 收敛，则其通项 aₙ 一定趋于 0。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '通项趋于 0 是级数收敛的必要条件，但不是充分条件。'),
('数学', 9, 'OBJECTIVE', 'SINGLE', '微分方程 y′ = y 的通解是哪一项？',
 '[{"key":"A","text":"y=Cx"},{"key":"B","text":"y=Ce^x"},{"key":"C","text":"y=C+x"},{"key":"D","text":"y=Ce^(-x)"}]',
 'B', NULL, '分离变量得 dy/y=dx，积分后得到 y=Ce^x。'),
('数学', 10, 'OBJECTIVE', 'SINGLE', '三阶单位矩阵的秩为多少？',
 '[{"key":"A","text":"0"},{"key":"B","text":"1"},{"key":"C","text":"3"},{"key":"D","text":"9"}]',
 'C', NULL, '三阶单位矩阵可逆，因此秩等于阶数 3。'),
('数学', 11, 'OBJECTIVE', 'MULTIPLE', '下列实对称矩阵中，正定矩阵有哪些？（多选）',
 '[{"key":"A","text":"[[2,0],[0,3]]"},{"key":"B","text":"[[1,2],[2,1]]"},{"key":"C","text":"二阶单位矩阵"},{"key":"D","text":"[[0,1],[1,0]]"}]',
 'A,C', NULL, 'A 的顺序主子式为 2、6，单位矩阵特征值均为正；B、D 均有负特征值。'),
('数学', 12, 'OBJECTIVE', 'JUDGE', '判断：函数在某点可导，则函数在该点一定连续。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '可导必连续，但连续不一定可导。'),
('数学', 1, 'SUBJECTIVE', 'SUBJECTIVE', '求极限 lim(x→0) (1-cos x) / x^2，并写出主要推导过程。',
 NULL, '利用 1-cos x = 2sin^2(x/2)，或等价无穷小 1-cos x ~ x^2/2，可得原极限为 1/2。',
 '1-cosx,等价无穷小,x^2/2,1/2', '考查等价无穷小与重要极限。'),
('数学', 2, 'SUBJECTIVE', 'SUBJECTIVE', '计算定积分 ∫(0→π) sin x dx，并说明牛顿-莱布尼茨公式的使用。',
 NULL, 'sin x 的一个原函数为 -cos x，因此原式 = [-cos x](0→π) = -cosπ+cos0 = 1+1 = 2。',
 '原函数,-cosx,牛顿-莱布尼茨,2', '注意代入上限与下限时的符号。'),
('数学', 3, 'SUBJECTIVE', 'SUBJECTIVE', '求微分方程 y′ + y = e^x 满足 y(0)=1 的特解。',
 NULL, '对应齐次方程通解为 Ce^(-x)，设特解 y=ae^x，代入得 2a=1，即 a=1/2。由 y(0)=1 得 C=1/2，故 y=(e^x+e^(-x))/2。',
 '齐次通解,Ce^(-x),特解,e^x,e^(-x)', '采用齐次通解加非齐次特解的方法。'),
('数学', 4, 'SUBJECTIVE', 'SUBJECTIVE', '求矩阵 A=[[1,2],[0,3]] 的全部特征值与对应特征向量。',
 NULL, '特征方程 (λ-1)(λ-3)=0，特征值为 1、3。λ=1 时特征向量为 k(1,0)^T；λ=3 时特征向量为 k(1,1)^T，其中 k≠0。',
 '特征方程,1,3,(1,0),(1,1)', '上三角矩阵的特征值为主对角线元素。'),
('数学', 5, 'SUBJECTIVE', 'SUBJECTIVE', '求函数 f(x)=x^2-4x+3 的单调区间与极值。',
 NULL, 'f′(x)=2x-4。x<2 时导数小于 0，函数单调递减；x>2 时导数大于 0，函数单调递增；在 x=2 处取得极小值 f(2)=-1，无极大值。',
 '2x-4,单调递减,单调递增,x=2,极小值-1', '通过导数符号确定单调区间和极值。'),
('数学', 6, 'SUBJECTIVE', 'SUBJECTIVE', '解线性方程组：x+y+z=6，x-y=0，y+z=4。',
 NULL, '由 x-y=0 得 x=y。将其余两式相减得 x=2，因此 y=2，再由 y+z=4 得 z=2。唯一解为 (x,y,z)=(2,2,2)。',
 '消元,x=y,唯一解,2,2,2', '使用消元法依次求解三个未知数。');

-- 英语题库：12 道客观题 + 6 道主观题
INSERT INTO `tmp_mock_question_bank`
(`exam_subject`, `pool_no`, `q_kind`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `analysis`) VALUES
('英语', 1, 'OBJECTIVE', 'SINGLE', 'The word "substantial" is closest in meaning to ______.',
 '[{"key":"A","text":"slight"},{"key":"B","text":"considerable"},{"key":"C","text":"temporary"},{"key":"D","text":"uncertain"}]',
 'B', NULL, 'substantial 在此意为“大量的、可观的”，与 considerable 接近。'),
('英语', 2, 'OBJECTIVE', 'SINGLE', 'By the time we arrived, the meeting ______.',
 '[{"key":"A","text":"begins"},{"key":"B","text":"has begun"},{"key":"C","text":"had begun"},{"key":"D","text":"will begin"}]',
 'C', NULL, '主句动作发生在 arrived 之前，应使用过去完成时 had begun。'),
('英语', 3, 'OBJECTIVE', 'SINGLE', 'Either the students or the teacher ______ responsible for the activity.',
 '[{"key":"A","text":"is"},{"key":"B","text":"are"},{"key":"C","text":"be"},{"key":"D","text":"were"}]',
 'A', NULL, 'either...or... 连接主语时，谓语通常遵循就近原则，与 the teacher 一致。'),
('英语', 4, 'OBJECTIVE', 'MULTIPLE', 'Which words can be synonyms of "essential"? （多选）',
 '[{"key":"A","text":"vital"},{"key":"B","text":"indispensable"},{"key":"C","text":"trivial"},{"key":"D","text":"crucial"}]',
 'A,B,D', NULL, 'vital、indispensable、crucial 均可表示“至关重要的”；trivial 意为“琐碎的”。'),
('英语', 5, 'OBJECTIVE', 'JUDGE', 'True or False: "He suggested to go for a walk" is grammatically correct.',
 '[{"key":"T","text":"True"},{"key":"F","text":"False"}]',
 'F', NULL, 'suggest 后通常接动名词，应改为 He suggested going for a walk。'),
('英语', 6, 'OBJECTIVE', 'SINGLE', 'The bridge ______ last year.',
 '[{"key":"A","text":"completed"},{"key":"B","text":"was completed"},{"key":"C","text":"has completed"},{"key":"D","text":"completes"}]',
 'B', NULL, '桥与 complete 为被动关系，且 last year 表示过去时间，故用一般过去时的被动语态。'),
('英语', 7, 'OBJECTIVE', 'SINGLE', 'The word "candid" most nearly means ______.',
 '[{"key":"A","text":"frank"},{"key":"B","text":"vague"},{"key":"C","text":"hostile"},{"key":"D","text":"cautious"}]',
 'A', NULL, 'candid 意为“坦率的、直言的”，与 frank 同义。'),
('英语', 8, 'OBJECTIVE', 'MULTIPLE', 'Which of the following sentences are grammatically correct? （多选）',
 '[{"key":"A","text":"She is good at swimming."},{"key":"B","text":"He suggested taking a break."},{"key":"C","text":"I look forward to hearing from you."},{"key":"D","text":"Despite of the rain, we went out."}]',
 'A,B,C', NULL, 'despite 后不接 of；若使用 in spite of 则正确。'),
('英语', 9, 'OBJECTIVE', 'JUDGE', 'True or False: "Little did he know what would happen next" uses correct inversion.',
 '[{"key":"T","text":"True"},{"key":"F","text":"False"}]',
 'T', NULL, '否定或半否定副词 little 位于句首时，主句使用部分倒装。'),
('英语', 10, 'OBJECTIVE', 'SINGLE', 'If I ______ you, I would accept the offer.',
 '[{"key":"A","text":"am"},{"key":"B","text":"was"},{"key":"C","text":"were"},{"key":"D","text":"will be"}]',
 'C', NULL, '与现在事实相反的虚拟条件句中，be 动词通常用 were。'),
('英语', 11, 'OBJECTIVE', 'SINGLE', 'In "The report was concise and clear", "concise" means ______.',
 '[{"key":"A","text":"long and detailed"},{"key":"B","text":"brief and clear"},{"key":"C","text":"complex and abstract"},{"key":"D","text":"persuasive and emotional"}]',
 'B', NULL, 'concise 表示“简明的、简洁的”。'),
('英语', 12, 'OBJECTIVE', 'MULTIPLE', 'Which expressions are suitable for formal academic writing? （多选）',
 '[{"key":"A","text":"However"},{"key":"B","text":"Therefore"},{"key":"C","text":"In addition"},{"key":"D","text":"Wanna"}]',
 'A,B,C', NULL, 'However、Therefore、In addition 均为正式衔接语；wanna 属非正式口语。'),
('英语', 1, 'SUBJECTIVE', 'SUBJECTIVE', 'Translate into Chinese: Scientific progress depends not only on individual talent but also on sustained cooperation.',
 NULL, '科学进步不仅取决于个人才能，还取决于持续的合作。',
 '科学进步,不仅,个人才能,持续合作', '注意 not only...but also... 的并列结构。'),
('英语', 2, 'SUBJECTIVE', 'SUBJECTIVE', 'Translate into Chinese: A growing body of evidence suggests that regular exercise improves both physical and mental health.',
 NULL, '越来越多的证据表明，经常锻炼能够改善身体健康和心理健康。',
 '越来越多,证据,经常锻炼,身体健康,心理健康', 'a growing body of evidence 译为“越来越多的证据”。'),
('英语', 3, 'SUBJECTIVE', 'SUBJECTIVE', 'Translate into Chinese: What matters most is not how many books we read, but how deeply we understand them.',
 NULL, '最重要的不是我们读了多少本书，而是我们对这些书理解得有多深。',
 '最重要,不是,多少本书,理解,多深', 'what 引导主语从句，not...but... 表示“不是……而是……”。'),
('英语', 4, 'SUBJECTIVE', 'SUBJECTIVE', '将下面句子翻译成英文：尽管面临许多困难，她仍然坚持自己的目标。',
 NULL, 'Despite many difficulties, she still sticks to her goal. 或 Although she faces many difficulties, she still persists in pursuing her goal.',
 'Despite,Although,difficulties,sticks to,goal', '可使用 despite 加名词短语或 although 引导让步状语从句。'),
('英语', 5, 'SUBJECTIVE', 'SUBJECTIVE', '将下面句子翻译成英文：只有通过不断实践，我们才能真正掌握这项技能。',
 NULL, 'Only through continuous practice can we truly master this skill.',
 'Only through,continuous practice,can we,truly master,skill', 'only 加状语位于句首时使用部分倒装 can we。'),
('英语', 6, 'SUBJECTIVE', 'SUBJECTIVE', '将下面句子翻译成英文：这项政策旨在为年轻人创造更多就业机会。',
 NULL, 'This policy aims to create more employment opportunities for young people. 或 This policy is intended to create more job opportunities for young people.',
 'policy,aims to,create,employment opportunities,young people', 'aim to do 与 be intended to do 均可表示“旨在”。');

-- 政治题库：12 道客观题 + 6 道主观题
INSERT INTO `tmp_mock_question_bank`
(`exam_subject`, `pool_no`, `q_kind`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `analysis`) VALUES
('政治', 1, 'OBJECTIVE', 'SINGLE', '商品的二因素是指什么？',
 '[{"key":"A","text":"价值与交换价值"},{"key":"B","text":"使用价值与价值"},{"key":"C","text":"具体劳动与抽象劳动"},{"key":"D","text":"私人劳动与社会劳动"}]',
 'B', NULL, '商品是使用价值和价值的统一体，具体劳动与抽象劳动是劳动二重性。'),
('政治', 2, 'OBJECTIVE', 'SINGLE', '剩余价值的源泉是什么？',
 '[{"key":"A","text":"机器设备"},{"key":"B","text":"流通领域"},{"key":"C","text":"雇佣工人的剩余劳动"},{"key":"D","text":"资本家的管理劳动"}]',
 'C', NULL, '剩余价值由雇佣工人的剩余劳动创造，体现资本主义剥削关系。'),
('政治', 3, 'OBJECTIVE', 'MULTIPLE', '实践的基本特征包括哪些？（多选）',
 '[{"key":"A","text":"客观实在性"},{"key":"B","text":"自觉能动性"},{"key":"C","text":"社会历史性"},{"key":"D","text":"纯粹观念性"}]',
 'A,B,C', NULL, '实践具有客观实在性、自觉能动性和社会历史性，不是纯粹观念活动。'),
('政治', 4, 'OBJECTIVE', 'JUDGE', '判断：生产力与生产关系、经济基础与上层建筑的矛盾是社会基本矛盾。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '这两对矛盾贯穿人类社会发展过程，是社会基本矛盾。'),
('政治', 5, 'OBJECTIVE', 'SINGLE', '检验认识真理性的唯一标准是什么？',
 '[{"key":"A","text":"权威意见"},{"key":"B","text":"逻辑证明"},{"key":"C","text":"社会实践"},{"key":"D","text":"多数人赞同"}]',
 'C', NULL, '实践是检验认识真理性的唯一标准，逻辑证明不能代替实践检验。'),
('政治', 6, 'OBJECTIVE', 'MULTIPLE', '下列属于新发展理念内容的有哪些？（多选）',
 '[{"key":"A","text":"创新"},{"key":"B","text":"协调"},{"key":"C","text":"绿色"},{"key":"D","text":"共享"}]',
 'A,B,C,D', NULL, '新发展理念包括创新、协调、绿色、开放、共享，四项均属于其内容。'),
('政治', 7, 'OBJECTIVE', 'SINGLE', '全面依法治国的总目标是什么？',
 '[{"key":"A","text":"建设中国特色社会主义法治体系、建设社会主义法治国家"},{"key":"B","text":"只完善刑事法律"},{"key":"C","text":"以政策代替法律"},{"key":"D","text":"仅提高司法效率"}]',
 'A', NULL, '全面依法治国总目标是建设中国特色社会主义法治体系、建设社会主义法治国家。'),
('政治', 8, 'OBJECTIVE', 'MULTIPLE', '社会主义核心价值观中属于社会层面的有哪些？（多选）',
 '[{"key":"A","text":"自由"},{"key":"B","text":"平等"},{"key":"C","text":"公正"},{"key":"D","text":"法治"}]',
 'A,B,C,D', NULL, '自由、平等、公正、法治是社会层面的价值取向。'),
('政治', 9, 'OBJECTIVE', 'JUDGE', '判断：改革是社会主义制度的自我完善和发展。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '社会主义改革不是改变社会主义制度的根本性质，而是其自我完善和发展。'),
('政治', 10, 'OBJECTIVE', 'SINGLE', '新民主主义革命的领导力量是哪个阶级？',
 '[{"key":"A","text":"农民阶级"},{"key":"B","text":"无产阶级"},{"key":"C","text":"民族资产阶级"},{"key":"D","text":"城市小资产阶级"}]',
 'B', NULL, '无产阶级及其政党的领导是新民主主义革命取得胜利的根本保证。'),
('政治', 11, 'OBJECTIVE', 'MULTIPLE', '矛盾的基本属性包括哪些？（多选）',
 '[{"key":"A","text":"同一性"},{"key":"B","text":"斗争性"},{"key":"C","text":"普遍性"},{"key":"D","text":"特殊性"}]',
 'A,B', NULL, '同一性和斗争性是矛盾的基本属性，普遍性和特殊性是矛盾的重要原理但不是基本属性。'),
('政治', 12, 'OBJECTIVE', 'JUDGE', '判断：经济基础决定上层建筑，上层建筑对经济基础具有反作用。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '经济基础与上层建筑之间是决定作用与能动反作用的辩证关系。'),
('政治', 1, 'SUBJECTIVE', 'SUBJECTIVE', '简述社会存在与社会意识的辩证关系。',
 NULL, '社会存在决定社会意识，社会意识是社会存在的反映；社会意识具有相对独立性，并能动地反作用于社会存在，先进的社会意识促进社会发展，落后的社会意识阻碍社会发展。',
 '社会存在决定社会意识,反映,相对独立性,反作用', '从决定作用、相对独立性和反作用三个层次作答。'),
('政治', 2, 'SUBJECTIVE', 'SUBJECTIVE', '简述矛盾的普遍性与特殊性的辩证关系。',
 NULL, '矛盾的普遍性寓于特殊性之中，并通过特殊性表现出来；特殊性离不开普遍性。二者在一定条件下相互转化，要求坚持共性与个性的具体的历史的统一。',
 '普遍性寓于特殊性,特殊性离不开普遍性,相互转化,共性,个性', '该原理是坚持马克思主义基本原理同具体实际相结合的重要哲学依据。'),
('政治', 3, 'SUBJECTIVE', 'SUBJECTIVE', '简述新发展理念的主要内容及其内在联系。',
 NULL, '新发展理念包括创新、协调、绿色、开放、共享。创新注重解决发展动力问题，协调注重解决发展不平衡问题，绿色注重解决人与自然和谐问题，开放注重解决发展内外联动问题，共享注重解决社会公平正义问题。五者相互贯通、相互促进，是内在联系的集合体。',
 '创新,协调,绿色,开放,共享,相互贯通,相互促进', '既要完整列出五个方面，也要说明其整体性。'),
('政治', 4, 'SUBJECTIVE', 'SUBJECTIVE', '简述人民群众在历史发展中的作用。',
 NULL, '人民群众是社会历史的主体，是历史的创造者。人民群众是社会物质财富的创造者、社会精神财富的创造者，也是社会变革的决定力量。因此要坚持群众观点和群众路线。',
 '人民群众,历史创造者,物质财富,精神财富,社会变革,决定力量', '从三个方面说明创造作用，并指出方法论要求。'),
('政治', 5, 'SUBJECTIVE', 'SUBJECTIVE', '简述实践是认识的基础的主要表现。',
 NULL, '实践是认识的来源，是认识发展的动力，是认识的目的，也是检验认识真理性的唯一标准。认识从实践中产生并服务于实践。',
 '来源,动力,目的,检验认识真理性,唯一标准', '四个方面缺一不可，并注意落脚到实践。'),
('政治', 6, 'SUBJECTIVE', 'SUBJECTIVE', '简述全面深化改革必须坚持的正确方向。',
 NULL, '全面深化改革必须坚持党的领导，坚持和完善中国特色社会主义制度，推进国家治理体系和治理能力现代化；坚持以人民为中心，促进社会公平正义、增进人民福祉，既不能走封闭僵化的老路，也不能走改旗易帜的邪路。',
 '党的领导,中国特色社会主义制度,国家治理体系,治理能力现代化,以人民为中心', '重点答出制度方向、治理目标和价值立场。');

-- 计算机题库：12 道客观题 + 6 道主观题
INSERT INTO `tmp_mock_question_bank`
(`exam_subject`, `pool_no`, `q_kind`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `analysis`) VALUES
('计算机', 1, 'OBJECTIVE', 'SINGLE', '栈的插入和删除操作遵循什么原则？',
 '[{"key":"A","text":"先进先出"},{"key":"B","text":"后进先出"},{"key":"C","text":"优先级最高先出"},{"key":"D","text":"随机存取"}]',
 'B', NULL, '栈只允许在栈顶操作，遵循后进先出（LIFO）原则。'),
('计算机', 2, 'OBJECTIVE', 'SINGLE', '在长度为 n 的有序顺序表中进行二分查找，时间复杂度是多少？',
 '[{"key":"A","text":"O(1)"},{"key":"B","text":"O(log n)"},{"key":"C","text":"O(n)"},{"key":"D","text":"O(n log n)"}]',
 'B', NULL, '每次比较将查找范围约减半，时间复杂度为 O(log n)。'),
('计算机', 3, 'OBJECTIVE', 'JUDGE', '判断：队列通常在队尾插入元素、在队头删除元素。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '队列遵循先进先出（FIFO）原则。'),
('计算机', 4, 'OBJECTIVE', 'MULTIPLE', '下列属于线性结构的有哪些？（多选）',
 '[{"key":"A","text":"线性表"},{"key":"B","text":"栈"},{"key":"C","text":"队列"},{"key":"D","text":"二叉树"}]',
 'A,B,C', NULL, '线性表、栈和队列均为线性结构，二叉树属于非线性结构。'),
('计算机', 5, 'OBJECTIVE', 'SINGLE', '具有 n 个顶点的无向完全图共有多少条边？',
 '[{"key":"A","text":"n-1"},{"key":"B","text":"n(n-1)/2"},{"key":"C","text":"n(n-1)"},{"key":"D","text":"n^2"}]',
 'B', NULL, '任意两个不同顶点之间都有一条无向边，边数为 n(n-1)/2。'),
('计算机', 6, 'OBJECTIVE', 'SINGLE', '下列排序算法中，通常属于稳定排序的是哪一种？',
 '[{"key":"A","text":"直接插入排序"},{"key":"B","text":"快速排序"},{"key":"C","text":"简单选择排序"},{"key":"D","text":"堆排序"}]',
 'A', NULL, '直接插入排序稳定；快速排序、简单选择排序和堆排序通常不稳定。'),
('计算机', 7, 'OBJECTIVE', 'MULTIPLE', '下列排序算法平均时间复杂度为 O(n log n) 的有哪些？（多选）',
 '[{"key":"A","text":"归并排序"},{"key":"B","text":"快速排序"},{"key":"C","text":"堆排序"},{"key":"D","text":"冒泡排序"}]',
 'A,B,C', NULL, '归并、快速、堆排序平均时间复杂度为 O(n log n)，冒泡排序为 O(n^2)。'),
('计算机', 8, 'OBJECTIVE', 'JUDGE', '判断：图的广度优先搜索通常借助队列实现。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, 'BFS 按层访问顶点，使用队列保存待访问顶点。'),
('计算机', 9, 'OBJECTIVE', 'SINGLE', '散列表中链地址法主要用于解决什么问题？',
 '[{"key":"A","text":"数据压缩"},{"key":"B","text":"散列冲突"},{"key":"C","text":"磁盘调度"},{"key":"D","text":"进程同步"}]',
 'B', NULL, '链地址法将散列到同一位置的元素组织成链表，用于处理散列冲突。'),
('计算机', 10, 'OBJECTIVE', 'SINGLE', 'TCP 协议工作在 OSI 参考模型的哪一层？',
 '[{"key":"A","text":"物理层"},{"key":"B","text":"数据链路层"},{"key":"C","text":"传输层"},{"key":"D","text":"应用层"}]',
 'C', NULL, 'TCP 是面向连接的可靠传输层协议。'),
('计算机', 11, 'OBJECTIVE', 'MULTIPLE', '操作系统中进程的基本状态通常包括哪些？（多选）',
 '[{"key":"A","text":"就绪态"},{"key":"B","text":"运行态"},{"key":"C","text":"阻塞态"},{"key":"D","text":"编译态"}]',
 'A,B,C', NULL, '经典三状态模型包括就绪、运行和阻塞，编译态不是进程基本状态。'),
('计算机', 12, 'OBJECTIVE', 'JUDGE', '判断：对二叉排序树进行中序遍历，可以得到递增有序序列。',
 '[{"key":"T","text":"正确"},{"key":"F","text":"错误"}]',
 'T', NULL, '二叉排序树左子树关键字小于根，右子树大于根，中序遍历结果递增。'),
('计算机', 1, 'SUBJECTIVE', 'SUBJECTIVE', '简述归并排序的基本思想、时间复杂度和空间复杂度。',
 NULL, '归并排序采用分治思想，将序列递归分成两半，分别排序后再归并两个有序序列。最好、平均、最坏时间复杂度均为 O(n log n)，通常需要 O(n) 辅助空间，且排序稳定。',
 '分治,递归,归并,O(n log n),O(n),稳定', '需说明分解、递归、归并及复杂度。'),
('计算机', 2, 'SUBJECTIVE', 'SUBJECTIVE', '简述 Dijkstra 算法求解单源最短路径的基本思想及适用条件。',
 NULL, 'Dijkstra 算法维护已确定最短路径的顶点集合，每次选择当前距离源点最近的未确定顶点，标记其最短距离并松弛相邻边，直到所有顶点处理完毕。该算法要求图中不存在负权边。',
 '单源最短路径,最近顶点,松弛,集合,非负权边', '贪心选择与非负权边条件是关键。'),
('计算机', 3, 'SUBJECTIVE', 'SUBJECTIVE', '比较栈与队列的逻辑特点，并分别给出一个典型应用。',
 NULL, '栈是后进先出的线性表，只允许在栈顶插入和删除，可用于函数调用、表达式求值或括号匹配；队列是先进先出的线性表，在队尾插入、队头删除，可用于缓冲区、任务调度或图的广度优先搜索。',
 '栈,后进先出,栈顶,函数调用,队列,先进先出,广度优先搜索', '比较操作原则并给出合理应用即可。'),
('计算机', 4, 'SUBJECTIVE', 'SUBJECTIVE', '已知二叉树根结点为 A，A 的左右孩子为 B、C，B 的左右孩子为 D、E，写出前序、中序和后序遍历序列。',
 NULL, '前序遍历为 A B D E C；中序遍历为 D B E A C；后序遍历为 D E B C A。',
 '前序,A B D E C,中序,D B E A C,后序,D E B C A', '分别按照根左右、左根右、左右根的顺序遍历。'),
('计算机', 5, 'SUBJECTIVE', 'SUBJECTIVE', '简述进程与线程的主要区别。',
 NULL, '进程是资源分配和独立调度的基本单位，拥有独立地址空间；线程是 CPU 调度的基本单位，同一进程内线程共享进程资源和地址空间。线程创建与切换开销通常小于进程，但一个线程异常可能影响整个进程。',
 '进程,资源分配,独立地址空间,线程,CPU调度,共享资源,切换开销', '围绕资源、调度、地址空间与开销比较。'),
('计算机', 6, 'SUBJECTIVE', 'SUBJECTIVE', '简述 TCP 三次握手建立连接的过程及其目的。',
 NULL, '第一次客户端发送 SYN；第二次服务器回复 SYN+ACK；第三次客户端发送 ACK。三次握手用于同步双方初始序列号、确认双方发送和接收能力正常，并防止失效的历史连接请求造成错误连接。',
 'SYN,SYN+ACK,ACK,初始序列号,发送接收能力,历史连接', '按三个步骤作答，并说明可靠建立连接的目的。');

DROP TEMPORARY TABLE IF EXISTS `tmp_mock_slots`;
CREATE TEMPORARY TABLE `tmp_mock_slots` (`question_no` int(11) NOT NULL PRIMARY KEY);
INSERT INTO `tmp_mock_slots` (`question_no`) VALUES (1), (2), (3), (4), (5), (6), (7), (8);

INSERT IGNORE INTO `mock_question_snapshot`
(`id`, `paper_id`, `question_no`, `q_type`, `question_text`, `options_json`, `reference_answer`, `keywords`, `score`, `analysis`, `create_time`, `update_time`)
SELECT
    p.`paper_id` * 100 + s.`question_no`,
    p.`paper_id`,
    s.`question_no`,
    b.`q_type`,
    b.`question_text`,
    b.`options_json`,
    b.`reference_answer`,
    b.`keywords`,
    IF(s.`question_no` <= 6, 10, 20),
    b.`analysis`,
    NOW(), NOW()
FROM `tmp_mock_paper_seed` p
JOIN `tmp_mock_slots` s ON 1 = 1
JOIN `tmp_mock_question_bank` b
  ON b.`exam_subject` = p.`exam_subject`
 AND b.`q_kind` = IF(s.`question_no` <= 6, 'OBJECTIVE', 'SUBJECTIVE')
 AND b.`pool_no` = IF(
       s.`question_no` <= 6,
       MOD(p.`seq` + s.`question_no` - 2, 12) + 1,
       MOD(p.`seq` + s.`question_no` - 8, 6) + 1
     );

DROP TEMPORARY TABLE IF EXISTS `tmp_mock_slots`;
DROP TEMPORARY TABLE IF EXISTS `tmp_mock_question_bank`;
DROP TEMPORARY TABLE IF EXISTS `tmp_mock_paper_seed`;
