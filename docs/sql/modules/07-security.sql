-- 安全加固增量迁移：数据库敏感字段加密（AES-256-GCM + ENCF: 前缀密文）
-- 加密后的密文长度远大于原文，需要先把承载密文的列放宽，否则写入会报 Data too long。
-- 密文格式：ENCF:Base64(iv + 密文)，由 EncryptedStringTypeHandler 透明加解密，业务代码无感知。
USE kaoyan;

SET NAMES utf8mb4;

-- real_name 由 varchar(20) 放宽到 varchar(255)：加密后约 52 字符，预留余量
ALTER TABLE `user` MODIFY COLUMN real_name VARCHAR(255) NULL;

-- 若后续把 phone / email 也纳入加密，可按同样方式放宽列长度：
-- ALTER TABLE `user` MODIFY COLUMN phone VARCHAR(255) NULL;
-- ALTER TABLE `user` MODIFY COLUMN email VARCHAR(255) NULL;

-- 主密钥不落库、不入库脚本：只从环境变量 SECURITY_CONFIG_KEY 读取，
-- 未配置时字段加密自动退化为明文透传（便于本地无密钥启动）。
