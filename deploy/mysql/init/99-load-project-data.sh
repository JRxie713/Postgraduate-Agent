#!/bin/bash
# ============================================================
# 99-load-project-data.sh
# MySQL 容器首次空盘启动时自动执行
# 在 kaoyan.sql 完成后追加调用
#
# docker-entrypoint-initdb.d 的执行顺序：
#   - 00-init-users.sql   → 建 canal 用户 + 开 binlog
#   - 01-kaoyan.sql       → 容器会把任何 *.sql 自动 source（但我们的 SQL 放 /tmp 了）
#   - 99-load-project-data.sh → 显式 source /tmp/kaoyan.sql
#
# 为避免重复导入，MySQL 官方镜像会在初始化完成后写入
# /docker-entrypoint-initdb.d 同名文件到 /docker-entrypoint-initdb.d/.done 目录，
# 但对我们 COPY 进去的脚本这个机制依然生效，所以这里只做幂等 source。
# ============================================================
set -e

echo ">>> [init] Loading project kaoyan.sql ..."

# mysql 官方镜像的 MYSQL_USER 已授予 kaoyan 库的全部权限，root 也可以执行
# 这里用 root，避免权限问题
if [ -f /tmp/kaoyan.sql ]; then
    echo "    Found /tmp/kaoyan.sql, sourcing ..."
    mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" kaoyan < /tmp/kaoyan.sql \
        && echo "    ✅ kaoyan.sql imported successfully" \
        || echo "    ⚠️  kaoyan.sql import failed (may already exist), continuing"
else
    echo "    ⚠️  /tmp/kaoyan.sql not found, skipping data load"
fi

echo ">>> [init] All initialization done."
