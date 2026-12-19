#!/bin/bash
# ============================================================
# 99-load-project-data.sh
# MySQL 官方 entrypoint 在 空数据卷 首次启动时自动执行 *.sql / *.sh
#
# 执行顺序（entrypoint-initdb.d 按文件名排序）：
#   00-init-users.sql        → 建 canal 用户 + 开 binlog
#   99-load-project-data.sh  → 本脚本：按顺序灌完整种子 + 增量补丁
#
# 全部脚本幂等（CREATE IF NOT EXISTS / INSERT IGNORE / 条件化 ALTER），
# 空盘首次启动、已有数据卷 re-up、手动单独 source 都不会报错。
# ============================================================
set -e

mysql_cmd() {
    mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" kaoyan "$@"
}

echo "============================================================"
echo ">>> [init] 开始数据库初始化..."
echo "============================================================"

# ---------- 1. 主种子 ----------
if [ -f /tmp/kaoyan.sql ]; then
    echo ">>> [1/5] 导入 kaoyan.sql ..."
    mysql_cmd < /tmp/kaoyan.sql \
        && echo "        ✅ kaoyan.sql done" \
        || echo "        ⚠️  kaoyan.sql 导入出错（可能已存在），继续..."
else
    echo ">>> [1/5] ⚠️  /tmp/kaoyan.sql 不存在，跳过"
fi

# ---------- 2. 安全加固：real_name 放宽到 255 ----------
if [ -f /tmp/07-security.sql ]; then
    echo ">>> [2/5] 补丁 07-security.sql（real_name 列宽）..."
    mysql_cmd < /tmp/07-security.sql \
        && echo "        ✅ real_name VARCHAR(255) done" \
        || echo "        ⚠️  出错跳过"
else
    echo ">>> [2/5] ⚠️  /tmp/07-security.sql 不存在，跳过"
fi

# ---------- 3. 模考模块：mock_paper.duration_seconds + 模考试卷 ----------
if [ -f /tmp/03-mock-exam.sql ]; then
    echo ">>> [3/5] 补丁 03-mock-exam.sql（模考表结构 + 试卷）..."
    mysql_cmd < /tmp/03-mock-exam.sql \
        && echo "        ✅ 模考模块 done" \
        || echo "        ⚠️  出错跳过"
else
    echo ">>> [3/5] ⚠️  /tmp/03-mock-exam.sql 不存在，跳过"
fi

# ---------- 4. 30 秒演示卷 ----------
if [ -f /tmp/20261219-mock-exam-30s-demo.sql ]; then
    echo ">>> [4/5] 补丁 20261219-mock-exam-30s-demo.sql（30s 演示卷）..."
    mysql_cmd < /tmp/20261219-mock-exam-30s-demo.sql \
        && echo "        ✅ 30s 演示卷 done" \
        || echo "        ⚠️  出错跳过"
else
    echo ">>> [4/5] ⚠️  /tmp/20261219-mock-exam-30s-demo.sql 不存在，跳过"
fi

# ---------- 5. RBAC 权限：学生/教师/管理员完整权限点 ----------
if [ -f /tmp/08-rbac-grant.sql ]; then
    echo ">>> [5/5] 补丁 08-rbac-grant.sql（RBAC 完整授权）..."
    mysql_cmd < /tmp/08-rbac-grant.sql \
        && echo "        ✅ RBAC 授权 done" \
        || echo "        ⚠️  出错跳过"
else
    echo ">>> [5/5] ⚠️  /tmp/08-rbac-grant.sql 不存在，跳过"
fi

echo "============================================================"
echo ">>> [init] 全部初始化完毕 ✅"
echo "============================================================"
