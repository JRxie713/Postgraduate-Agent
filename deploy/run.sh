#!/usr/bin/env bash
# ============================================================
# Postgraduate-Agent 一键部署脚本 (Linux / macOS / Git Bash)
#   chmod +x run.sh
#   ./run.sh                # 启动
#   ./run.sh --with-canal   # 启动 + Canal 增量同步
#   ./run.sh down           # 停止
#   ./run.sh clean          # 停止 + 删除卷
#   ./run.sh logs           # 实时日志
#   ./run.sh status         # 容器状态
#   ./run.sh rebuild        # 重新构建镜像
# ============================================================

set -euo pipefail
cd "$(dirname "$0")"

cyan='\033[36m'; green='\033[32m'; yellow='\033[33m'; red='\033[31m'; reset='\033[0m'
step() { echo -e "\n${cyan}▶ $1${reset}"; }
ok()   { echo -e "   ${green}✅ $1${reset}"; }
warn() { echo -e "   ${yellow}⚠️  $1${reset}"; }
err()  { echo -e "   ${red}❌ $1${reset}"; }

# ---------- 参数解析 ----------
ACTION="up"
WITH_CANAL=false
SKIP_BUILD=false
for arg in "$@"; do
    case "$arg" in
        up) ACTION="up" ;;
        down|stop) ACTION="down" ;;
        rebuild|restart) ACTION="rebuild" ;;
        build) ACTION="build" ;;
        logs) ACTION="logs" ;;
        status|ps) ACTION="status" ;;
        clean) ACTION="clean" ;;
        --with-canal) WITH_CANAL=true ;;
        --skip-build) SKIP_BUILD=true ;;
    esac
done

# ---------- 依赖 ----------
step "Checking prerequisites ..."
command -v docker >/dev/null 2>&1 || { err "docker not found"; exit 1; }
docker compose version >/dev/null 2>&1 || { err "docker compose not available"; exit 1; }
ok "Docker: $(docker --version)"
ok "Compose: $(docker compose version)"

[ -f .env.docker ] || { err ".env.docker not found"; exit 1; }

COMPOSE="docker compose -f docker-compose.yml --env-file .env.docker"

# ---------- 动作分派 ----------
case "$ACTION" in

    up)
        step "Starting Postgraduate-Agent stack ..."
        FLAGS=()
        $WITH_CANAL && { FLAGS+=(--profile canal); warn "Canal profile enabled"; }
        $SKIP_BUILD && { echo "   (skipping build)"; $COMPOSE up -d "${FLAGS[@]}"; } \
                    || $COMPOSE up -d --build "${FLAGS[@]}"

        step "Waiting for core services to become healthy ..."
        for s in mysql redis kafka elasticsearch; do
            printf "   %-20s" "$s"; o=0
            for _ in $(seq 1 60); do
                [ "$(docker inspect --format '{{.State.Health.Status}}' $s 2>/dev/null)" = "healthy" ] && o=1 && break
                sleep 3; printf "."
            done
            [ $o -eq 1 ] && ok "ready" || warn "still starting"
        done

        for s in backend_1 backend_2; do
            printf "   %-20s" "$s"; o=0
            for _ in $(seq 1 40); do
                [ "$(docker inspect --format '{{.State.Health.Status}}' $s 2>/dev/null)" = "healthy" ] && o=1 && break
                sleep 3; printf "."
            done
            [ $o -eq 1 ] && ok "ready" || warn "healthcheck not passed yet"
        done

        printf "   %-20s" "nginx"; o=0
        for _ in $(seq 1 20); do
            [ "$(docker inspect --format '{{.State.Health.Status}}' nginx 2>/dev/null)" = "healthy" ] && o=1 && break
            sleep 2; printf "."
        done
        [ $o -eq 1 ] && ok "ready" || warn "still starting"

        echo ""
        echo -e "=============================================="
        echo -e "  🚀  Postgraduate-Agent is UP!"
        echo ""
        echo -e "  🌐  前端入口 (Nginx + 负载均衡):  ${cyan}http://localhost:8088${reset}"
        echo -e "  🗄️  MySQL:    localhost:3380    user=kaoyan"
        echo -e "  🔴  Redis:    localhost:6380    pass=redis123456"
        echo -e "  📨  Kafka:    localhost:9092"
        echo -e "  🔍  ES:       http://localhost:9200"
        echo ""
        echo -e "  Load Balancer: backend_1 + backend_2 (least_conn for /api, ip_hash for /ws)"
        echo -e "=============================================="
        ;;

    down)    $COMPOSE down ;;
    rebuild) $COMPOSE up -d --build ;;
    build)   $COMPOSE build ;;
    logs)    $COMPOSE logs -f --tail 200 ;;
    status)  $COMPOSE ps ;;
    clean)
        read -rp "⚠️  This will DELETE ALL VOLUMES (data lost). Type YES to confirm: " r
        [ "$r" = "YES" ] && { $COMPOSE down -v --rmi local; ok "Cleaned"; } || echo "Aborted."
        ;;
esac
