#!/bin/bash
# ============================================================
# 99-load-project-data.sh
# MySQL 官方 entrypoint 在 空数据卷 首次启动时自动执行
# 本脚本：只灌主种子 kaoyan.sql（后续补丁由 99z-post-fix.sh 执行）
# ============================================================
set -e

if [ -f /tmp/kaoyan.sql ]; then
    echo ">>> [load] sourcing kaoyan.sql"
    mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" kaoyan < /tmp/kaoyan.sql \
        && echo "    OK kaoyan.sql" \
        || echo "    WARN kaoyan.sql failed (probably already applied)"
fi
