#!/bin/bash
# ============================================================
# 99z-post-fix.sh
# kaoyan.sql 导入完成之后执行增量修复，使新库结构与当前后端代码一致
# 文件名以 99z 开头，排在 99-load-project-data.sh 之后（字典序）
#
# 顺序：先建各模块表（01/02/04/05/06），再补字段/权限/演示卷
# 所有脚本幂等（CREATE TABLE IF NOT EXISTS / INSERT IGNORE / 条件化 ALTER）
# 09-chat-file-dedup.sql 不加——裸 ADD COLUMN 会报 Duplicate column
# ============================================================
set -e

run_sql() {
    local f="$1"
    if [ -f "$f" ]; then
        echo ">>> [post-fix] $f"
        mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" kaoyan < "$f" \
            && echo "    OK $f" \
            || echo "    WARN $f 已执行过或部分失败，继续"
    else
        echo ">>> [post-fix] MISSING $f"
    fi
}

# --- 各业务模块建表（全幂等） ---
run_sql /tmp/01-assistant.sql           # 导学助手：assistant_preference + 助教相关
run_sql /tmp/02-practice.sql            # 日常练习：practice_question_bank + 练习记录
run_sql /tmp/04-interview.sql           # 复试面试：interview_session + 面试官配置
run_sql /tmp/05-school-analytics.sql    # 院校分析：school_analytics 各表
run_sql /tmp/06-learning-center.sql     # 学习中心：learning_session + 打卡记录

# --- 已有补丁 ---
run_sql /tmp/07-security.sql            # user.real_name -> varchar(255)
run_sql /tmp/03-mock-exam.sql           # mock_paper.duration_seconds + 60 套试卷
run_sql /tmp/30s-demo.sql               # 30 秒演示卷
run_sql /tmp/08-rbac-grant.sql          # 学生组 8 / 教师组 15 / 管理员组 27
