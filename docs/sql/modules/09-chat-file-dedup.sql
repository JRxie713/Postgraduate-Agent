-- 已有数据库执行一次；全新数据库可直接使用 kaoyan.sql 中的最新 chat_file 定义。
ALTER TABLE `chat_file`
    ADD COLUMN `file_sha256` CHAR(64) DEFAULT NULL COMMENT '整文件 SHA-256，用于秒传去重' AFTER `storage_key`,
    ADD KEY `idx_file_sha256` (`file_sha256`);
