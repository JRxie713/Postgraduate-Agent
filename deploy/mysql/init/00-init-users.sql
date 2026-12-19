-- ============================================================
-- MySQL 容器首次启动自动执行（按文件名顺序 01-99）
-- 本文件：初始化 Canal 同步账号 + 开启 binlog ROW 模式
-- kaoyan.sql 表结构与数据通过 docker-entrypoint-initdb.d 直接导入
-- ============================================================

-- 1. 创建 Canal 消费账号（用于 binlog 增量同步）
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED BY 'canal123456';
GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;

-- 2. 确认 binlog 格式为 ROW（Canal 必需）
SET GLOBAL binlog_format = 'ROW';
SET GLOBAL binlog_row_image = 'FULL';

-- 3. 授权 kaoyan 用户访问 mysql 库（Canal server 需要读取 mysql 系统表）
GRANT SELECT ON mysql.* TO 'kaoyan'@'%';
FLUSH PRIVILEGES;
