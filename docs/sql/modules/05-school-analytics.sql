-- ============================================================
-- 第 5 组：择校、政策与实时热度分析
-- 文件：docs/sql/modules/05-school-analytics.sql
--
-- 说明：
--   1. 只新增本模块独占的 4 张表，不改动总库脚本 docs/sql/kaoyan.sql；
--   2. 示例院校数据写入现有 school_major 表，用固定 ID（9001 起）避免与其他组冲突，
--      语句为 INSERT IGNORE，重复执行不会报错、不会覆盖已有数据；
--   3. 执行方式：mysql -u root -p kaoyan < 05-school-analytics.sql
--      如果客户端默认字符集不是 utf8mb4（Windows 下常见为 latin1），
--      脚本开头的 SET NAMES utf8mb4 会保证中文按 UTF-8 解析，避免出现乱码。
-- ============================================================
use kaoyan;
SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 1. 行为埋点明细表：Kafka 消费端异步落库
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `school_behavior_event` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `event_id` varchar(32) DEFAULT NULL COMMENT '事件唯一 ID，Kafka 重放幂等键',
  `user_id` int DEFAULT NULL COMMENT '触发行为的用户 ID',
  `event_type` varchar(32) NOT NULL COMMENT 'VIEW/SEARCH/FAVORITE/UNFAVORITE/COMPARE/POLICY_CLICK/STAY',
  `school_name` varchar(80) DEFAULT NULL COMMENT '院校名称',
  `major_name` varchar(80) DEFAULT NULL COMMENT '专业名称',
  `region` varchar(40) DEFAULT NULL COMMENT '地区',
  `page` varchar(64) DEFAULT NULL COMMENT '来源页面',
  `source` varchar(32) DEFAULT 'web' COMMENT '客户端标识',
  `duration_ms` int DEFAULT NULL COMMENT '停留时长（毫秒），STAY 事件使用',
  `extra` varchar(500) DEFAULT NULL COMMENT '扩展信息 JSON',
  `event_time` datetime NOT NULL COMMENT '事件发生时间',
  `create_time` datetime NOT NULL COMMENT '入库时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_id` (`event_id`),
  KEY `idx_school_time` (`school_name`, `event_time`),
  KEY `idx_user_time` (`user_id`, `event_time`),
  KEY `idx_event_type` (`event_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第5组行为埋点明细表';

-- ------------------------------------------------------------
-- 2. 热度小时统计表：流式计算 5 秒窗口刷出后按小时合并
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `school_heat_stat` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `school_name` varchar(80) NOT NULL COMMENT '院校名称',
  `stat_hour` datetime NOT NULL COMMENT '统计小时',
  `view_count` int DEFAULT 0 COMMENT '浏览量',
  `search_count` int DEFAULT 0 COMMENT '搜索量',
  `favorite_count` int DEFAULT 0 COMMENT '收藏量',
  `cancel_count` int DEFAULT 0 COMMENT '取消收藏量',
  `compare_count` int DEFAULT 0 COMMENT '对比量',
  `policy_click_count` int DEFAULT 0 COMMENT '政策点击量',
  `stay_seconds` int DEFAULT 0 COMMENT '累计停留秒数',
  `heat_score` double DEFAULT 0 COMMENT '加权热度分',
  `create_time` datetime DEFAULT NULL COMMENT '记录创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '记录修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_school_hour` (`school_name`, `stat_hour`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第5组院校热度小时统计表';

-- ------------------------------------------------------------
-- 3. 订阅表：院校 / 地区 / 政策类型三种维度
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `school_subscription` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` int NOT NULL COMMENT '订阅用户',
  `subscribe_type` varchar(20) NOT NULL COMMENT 'SCHOOL / REGION / POLICY_TYPE',
  `target_key` varchar(100) NOT NULL COMMENT '院校名 / 地区名 / 政策类型',
  `notice_type` varchar(20) NOT NULL DEFAULT '' COMMENT '政策类型过滤，空串表示不限',
  `enabled` tinyint(1) DEFAULT 1 COMMENT '是否启用',
  `create_time` datetime DEFAULT NULL COMMENT '记录创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '记录修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_sub` (`user_id`, `subscribe_type`, `target_key`, `notice_type`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第5组政策/院校订阅表';

-- ------------------------------------------------------------
-- 4. 埋点日志动态配置表：开关、采样率、日志级别
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `event_log_config` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `event_type` varchar(32) NOT NULL COMMENT '事件类型',
  `enabled` tinyint(1) DEFAULT 1 COMMENT '是否采集',
  `sample_rate` double DEFAULT 1 COMMENT '采样率 0~1',
  `log_level` varchar(10) DEFAULT 'INFO' COMMENT '日志级别 TRACE/DEBUG/INFO/WARN/ERROR/OFF',
  `description` varchar(200) DEFAULT NULL COMMENT '配置说明',
  `update_by` varchar(50) DEFAULT NULL COMMENT '最后修改人',
  `update_time` datetime DEFAULT NULL COMMENT '记录修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_type` (`event_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第5组埋点日志动态配置表';

-- ------------------------------------------------------------
-- 5. 死信事件持久化表：消费重试超限的坏消息从死信主题落库，
--    可在运行链路页查询错误原因、查看重试次数，并补偿重放回主主题
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `school_dlq_event` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `event_id` varchar(32) NOT NULL COMMENT '事件唯一 ID，与行为事件表对齐，死信去重幂等键',
  `user_id` int DEFAULT NULL COMMENT '触发行为的用户 ID',
  `event_type` varchar(32) DEFAULT NULL COMMENT 'VIEW/SEARCH/FAVORITE/UNFAVORITE/COMPARE/POLICY_CLICK/STAY',
  `school_name` varchar(80) DEFAULT NULL COMMENT '院校名称',
  `payload` text COMMENT '原始 Kafka 消息载荷（行为事件 JSON），重放时原样投回主主题',
  `error` varchar(500) DEFAULT NULL COMMENT '落库/聚合失败记录的异常原因',
  `retry_count` int DEFAULT 0 COMMENT '进入死信前已经重试的次数',
  `replayed` tinyint(1) DEFAULT 0 COMMENT '是否已补偿重放回主主题：0 否，1 是',
  `failed_at` datetime DEFAULT NULL COMMENT '进入死信的时间',
  `create_time` datetime NOT NULL COMMENT '入库时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_id` (`event_id`),
  KEY `idx_failed_at` (`failed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第5组死信事件持久化表';

-- ------------------------------------------------------------
-- 6. 示例院校数据（写入现有 school_major，固定 ID 9001~9025）
--    分数与报录比为演示用示例值，可按实际院校简章替换
-- ------------------------------------------------------------
INSERT IGNORE INTO `school_major`
(`id`, `school`, `major`, `enroll_num`, `ratio`, `score_line`, `exam_subjects`, `ref_books`, `create_time`, `update_time`)
VALUES
(9001, '上海交通大学', '计算机科学与技术', 30, 12.0, 385, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9002, '华中科技大学', '计算机科学与技术', 55, 9.5, 370, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9003, '北京邮电大学', '计算机科学与技术', 50, 10.0, 365, '思想政治理论/英语一/数学一/408', '《计算机网络》《数据结构》', NOW(), NOW()),
(9004, '四川大学', '计算机科学与技术', 45, 8.5, 360, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9005, '电子科技大学', '计算机科学与技术', 60, 9.2, 355, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9006, '西安电子科技大学', '计算机科学与技术', 80, 8.0, 350, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9007, '重庆大学', '计算机科学与技术', 40, 7.4, 345, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9008, '西南交通大学', '计算机技术', 50, 4.5, 330, '思想政治理论/英语二/数学二/专业综合', '《数据结构》《程序设计基础》', NOW(), NOW()),
(9009, '四川师范大学', '计算机科学与技术', 25, 3.2, 310, '思想政治理论/英语一/数学一/专业综合', '《数据结构》', NOW(), NOW()),
(9010, '成都理工大学', '计算机技术', 30, 2.8, 300, '思想政治理论/英语二/数学二/专业综合', '《程序设计基础》', NOW(), NOW()),
(9011, '成都信息工程大学', '计算机技术', 35, 2.2, 295, '思想政治理论/英语二/数学二/专业综合', '《程序设计基础》', NOW(), NOW()),
(9012, '西华大学', '计算机技术', 20, 1.8, 290, '思想政治理论/英语二/数学二/专业综合', '《程序设计基础》', NOW(), NOW()),
(9013, '电子科技大学', '电子信息', 70, 6.5, 340, '思想政治理论/英语一/数学一/专业基础', '《信号与系统》', NOW(), NOW()),
(9014, '重庆邮电大学', '电子信息', 40, 3.5, 315, '思想政治理论/英语二/数学二/专业基础', '《通信原理》', NOW(), NOW()),
(9015, '西南石油大学', '电子信息', 20, 2.4, 300, '思想政治理论/英语二/数学二/专业基础', '《电子技术基础》', NOW(), NOW());

-- 追加院校 9016~9025：补充 9 所热门 985 与深圳大学，扩大学校可选范围
INSERT IGNORE INTO `school_major`
(`id`, `school`, `major`, `enroll_num`, `ratio`, `score_line`, `exam_subjects`, `ref_books`, `create_time`, `update_time`)
VALUES
(9016, '浙江大学', '计算机科学与技术', 45, 11.0, 390, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9017, '南京大学', '计算机科学与技术', 40, 10.0, 380, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9018, '北京航空航天大学', '计算机科学与技术', 35, 9.0, 375, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9019, '西安交通大学', '计算机科学与技术', 50, 8.5, 365, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9020, '中国科学技术大学', '计算机科学与技术', 30, 13.0, 395, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9021, '武汉大学', '计算机科学与技术', 45, 8.0, 355, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9022, '中山大学', '计算机科学与技术', 40, 8.5, 360, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机网络》', NOW(), NOW()),
(9023, '同济大学', '计算机科学与技术', 35, 9.0, 370, '思想政治理论/英语一/数学一/408', '《数据结构》《计算机组成原理》', NOW(), NOW()),
(9024, '哈尔滨工业大学', '计算机科学与技术', 60, 9.0, 370, '思想政治理论/英语一/数学一/408', '《数据结构》《操作系统》', NOW(), NOW()),
(9025, '深圳大学', '计算机技术', 40, 4.0, 330, '思想政治理论/英语二/数学二/专业综合', '《数据结构》《程序设计基础》', NOW(), NOW());

-- ------------------------------------------------------------
-- 6. 埋点日志默认配置（7 类事件，全量采集、INFO 级别）
-- ------------------------------------------------------------
INSERT IGNORE INTO `event_log_config`
(`event_type`, `enabled`, `sample_rate`, `log_level`, `description`, `update_by`, `update_time`)
VALUES
('VIEW', 1, 1.0, 'INFO', '院校浏览：打开院校卡片或详情页', 'system', NOW()),
('SEARCH', 1, 1.0, 'INFO', '择校条件提交 / 搜索院校', 'system', NOW()),
('FAVORITE', 1, 1.0, 'INFO', '收藏院校，热度权重 5', 'system', NOW()),
('UNFAVORITE', 1, 1.0, 'INFO', '取消收藏，热度权重 -3', 'system', NOW()),
('COMPARE', 1, 1.0, 'INFO', '加入院校对比，热度权重 3', 'system', NOW()),
('POLICY_CLICK', 1, 1.0, 'INFO', '点击政策标题，热度权重 2', 'system', NOW()),
('STAY', 1, 1.0, 'INFO', '详情页停留时长，按分钟追加权重', 'system', NOW());

-- 校验：四张表与示例数据
-- SELECT COUNT(*) FROM school_major WHERE id BETWEEN 9001 AND 9025;
-- SELECT event_type, enabled, sample_rate, log_level FROM event_log_config;

-- ------------------------------------------------------------
-- 7. 旧库升级：为已存在的 school_behavior_event 补 event_id 幂等键
--    新库执行上面的 CREATE TABLE 已经包含该列与唯一索引，不需要再执行本节；
--    旧库只在首次升级时执行一次，重复执行会报 Duplicate column/key。
-- ------------------------------------------------------------
-- ALTER TABLE `school_behavior_event`
--   ADD COLUMN `event_id` varchar(32) DEFAULT NULL COMMENT '事件唯一 ID，Kafka 重放幂等键' AFTER `id`;
-- ALTER TABLE `school_behavior_event`
--   ADD UNIQUE KEY `uk_event_id` (`event_id`);
