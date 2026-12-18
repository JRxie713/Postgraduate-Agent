-- RBAC 权限联动补齐：让权限组真正控制 6 个业务模块的学生端接口
--
-- 背景：
--   权限点目录已扩展到 11 模块 27 点，接口侧也补了 @PreAuthorize，
--   但 zt_grouppriv 里各组仍只有最初的 policy / rbac / user 授权，
--   学生登录后会因为缺少 school/mock/chat/interview/checkin/search 的权限点而被 403。
--
-- 本脚本按“最小可用”原则补授权（唯一键 uk_group_priv 保证可重复执行）：
--   学生组：6 个模块的查看权 + 聊天收发与上传（chat:manage）
--   教师组：学生组全部 + 各模块管理权（可出卷、批改、改院校数据、清学习缓存等）
--   管理员组：27 个权限点全量（ADMIN 角色本身另有直通，这里只是让界面显示完整）
--
-- 注意：
--   1. 执行后若后端已启动，需要等待 Redis 权限缓存过期（30 分钟），或清空 auth:perm:* 键；
--      通过管理界面保存一次任意权限组也会触发缓存清理。
--   2. 如果之后在界面上手工调整过这些组，再执行本脚本会补回缺失项（不会删除已有项）。
USE kaoyan;

SET NAMES utf8mb4;

-- ========== 学生组（group_id = 1）==========
INSERT IGNORE INTO zt_grouppriv (group_id, module, method) VALUES
    (1, 'policy', 'view'),
    (1, 'school', 'view'),
    (1, 'mock', 'view'),
    (1, 'chat', 'view'),
    (1, 'chat', 'manage'),
    (1, 'interview', 'view'),
    (1, 'checkin', 'view'),
    (1, 'search', 'view');

-- ========== 教师组（group_id = 2）==========
INSERT IGNORE INTO zt_grouppriv (group_id, module, method) VALUES
    (2, 'policy', 'view'),
    (2, 'policy', 'create'),
    (2, 'policy', 'update'),
    (2, 'school', 'view'),
    (2, 'school', 'manage'),
    (2, 'mock', 'view'),
    (2, 'mock', 'manage'),
    (2, 'chat', 'view'),
    (2, 'chat', 'manage'),
    (2, 'interview', 'view'),
    (2, 'interview', 'manage'),
    (2, 'checkin', 'view'),
    (2, 'checkin', 'manage'),
    (2, 'search', 'view'),
    (2, 'search', 'manage');

-- ========== 管理员组（group_id = 3）：27 个权限点全量 ==========
INSERT IGNORE INTO zt_grouppriv (group_id, module, method) VALUES
    (3, 'user', 'view'),
    (3, 'user', 'create'),
    (3, 'user', 'update'),
    (3, 'user', 'delete'),
    (3, 'user', 'unlock'),
    (3, 'policy', 'view'),
    (3, 'policy', 'create'),
    (3, 'policy', 'update'),
    (3, 'policy', 'delete'),
    (3, 'rbac', 'view'),
    (3, 'rbac', 'manage'),
    (3, 'school', 'view'),
    (3, 'school', 'manage'),
    (3, 'mock', 'view'),
    (3, 'mock', 'manage'),
    (3, 'chat', 'view'),
    (3, 'chat', 'manage'),
    (3, 'interview', 'view'),
    (3, 'interview', 'manage'),
    (3, 'checkin', 'view'),
    (3, 'checkin', 'manage'),
    (3, 'search', 'view'),
    (3, 'search', 'manage'),
    (3, 'dashboard', 'view'),
    (3, 'dashboard', 'manage'),
    (3, 'pipeline', 'view'),
    (3, 'pipeline', 'manage');
