# ============================================================
# Postgraduate-Agent 一键部署脚本（Windows PowerShell）
# 使用：在 PowerShell 里 cd 到 deploy/ 目录后执行 .\run.ps1
# 若执行策略拦截：Set-ExecutionPolicy -Scope Process Bypass
# ============================================================

param(
    [ValidateSet("up","down","restart","logs","build","clean","status")]
    [string]$Action = "up",

    [switch]$SkipBuild,
    [switch]$WithCanal
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path $PSScriptRoot -Parent
Set-Location $PSScriptRoot

# ---------- 颜色输出辅助 ----------
function Write-Step  { param($m) Write-Host "`n▶ $m" -ForegroundColor Cyan }
function Write-OK    { param($m) Write-Host "   ✅ $m" -ForegroundColor Green }
function Write-Warn  { param($m) Write-Host "   ⚠️  $m" -ForegroundColor Yellow }
function Write-Err   { param($m) Write-Host "   ❌ $m" -ForegroundColor Red }

# ---------- 依赖检查 ----------
Write-Step "Checking prerequisites ..."

$docker = Get-Command docker -ErrorAction SilentlyContinue
if (-not $docker) { Write-Err "docker not found, please install Docker Desktop"; exit 1 }

$composeCmd = $null
try { docker compose version 2>$null | Out-Null; $composeCmd = "docker compose" } catch {}
if (-not $composeCmd) {
    try { docker-compose version 2>$null | Out-Null; $composeCmd = "docker-compose" } catch {}
}
if (-not $composeCmd) { Write-Err "docker compose plugin or docker-compose not found"; exit 1 }
Write-OK "Docker: $(& docker --version)"
Write-OK "Compose: $(& docker compose version)"

$envFile = Join-Path $PSScriptRoot ".env.docker"
if (-not (Test-Path $envFile)) {
    Write-Err ".env.docker not found at $envFile"; exit 1
}

# ---------- 根据 Action 执行 ----------
switch ($Action) {

    # ============ 启动 ============
    "up" {
        Write-Step "Starting Postgraduate-Agent stack ..."

        $flags = @("-f", "docker-compose.yml", "--env-file", ".env.docker")
        if ($WithCanal) { $flags += "--profile"; $flags += "canal"; Write-Warn "Canal profile enabled" }

        if ($SkipBuild) {
            Write-Host "   (skipping build, using existing images)" -ForegroundColor DarkGray
            & docker @flags up -d
        } else {
            & docker @flags up -d --build
        }
        if ($LASTEXITCODE -ne 0) { Write-Err "docker compose up failed"; exit 1 }

        Write-Step "Waiting for services to become healthy ..."
        $targets = @("mysql","redis","kafka","elasticsearch")
        foreach ($s in $targets) {
            Write-Host "   Waiting for $s ..." -NoNewline
            $ok = $false
            for ($i=0; $i -lt 60; $i++) {
                $h = & docker inspect --format '{{.State.Health.Status}}' $s 2>$null
                if ($h -eq "healthy") { $ok = $true; break }
                Start-Sleep -Seconds 3
                Write-Host "." -NoNewline
            }
            if ($ok) { Write-OK "$s ready" }
            else     { Write-Warn "$s not healthy yet, continuing anyway" }
        }

        # Backend 就绪检测（等它们的 healthcheck）
        Write-Host "   Waiting for backend_1, backend_2 ..." -NoNewline
        foreach ($s in @("backend_1","backend_2")) {
            $ok = $false
            for ($i=0; $i -lt 40; $i++) {
                $h = & docker inspect --format '{{.State.Health.Status}}' $s 2>$null
                if ($h -eq "healthy") { $ok = $true; break }
                Start-Sleep -Seconds 3
                Write-Host "." -NoNewline
            }
            if ($ok) { Write-OK "$s ready" } else { Write-Warn "$s healthcheck not passed" }
        }

        # Nginx 最后检查
        Write-Host "   Waiting for nginx ..." -NoNewline
        for ($i=0; $i -lt 20; $i++) {
            $h = & docker inspect --format '{{.State.Health.Status}}' nginx 2>$null
            if ($h -eq "healthy") { Write-OK "nginx ready"; break }
            Start-Sleep -Seconds 2
            Write-Host "." -NoNewline
        }

        Write-Step "======================================================"
        Write-Host "  🚀  Postgraduate-Agent is UP!" -ForegroundColor Green
        Write-Host ""
        Write-Host "  🌐  前端入口 (Nginx + 负载均衡):  http://localhost:8088"       -ForegroundColor Cyan
        Write-Host "  🗄️  MySQL:    localhost:3380    user=kaoyan  db=kaoyan"         -ForegroundColor DarkGray
        Write-Host "  🔴  Redis:    localhost:6380    pass=redis123456"               -ForegroundColor DarkGray
        Write-Host "  📨  Kafka:    localhost:9092"                                   -ForegroundColor DarkGray
        Write-Host "  🔍  ES:       http://localhost:9200"                            -ForegroundColor DarkGray
        Write-Host ""
        Write-Host "  Load Balancer: backend_1 + backend_2 (least_conn for /api, ip_hash for /ws)" -ForegroundColor DarkGray
        Write-Host ""
        Write-Host "  Commands:" -ForegroundColor DarkGray
        Write-Host "    .\run.ps1 logs         - 查看实时日志"
        Write-Host "    .\run.ps1 status       - 查看各容器状态"
        Write-Host "    .\run.ps1 down         - 停止"
        Write-Host "    .\run.ps1 clean        - 停止并删除卷（清空数据）"
        Write-Host "======================================================"
    }

    # ============ 停止 ============
    "down" {
        Write-Step "Stopping ..."
        & docker compose -f docker-compose.yml --env-file .env.docker down
        Write-OK "Stopped"
    }

    # ============ 重建 ============
    "restart" {
        Write-Step "Rebuilding & restarting ..."
        & docker compose -f docker-compose.yml --env-file .env.docker up -d --build
        Write-OK "Done"
    }

    # ============ 仅构建 ============
    "build" {
        Write-Step "Building images ..."
        & docker compose -f docker-compose.yml --env-file .env.docker build
        Write-OK "Build done"
    }

    # ============ 查看日志 ============
    "logs" {
        & docker compose -f docker-compose.yml --env-file .env.docker logs -f --tail 200
    }

    # ============ 查看状态 ============
    "status" {
        & docker compose -f docker-compose.yml --env-file .env.docker ps
    }

    # ============ 彻底清理 ============
    "clean" {
        Write-Warn "This will STOP containers and DELETE all volumes (data will be lost!)"
        $confirm = Read-Host "Type 'YES' to confirm"
        if ($confirm -eq "YES") {
            & docker compose -f docker-compose.yml --env-file .env.docker down -v --rmi local
            Write-OK "All stopped & cleaned"
        } else {
            Write-Host "Aborted."
        }
    }
}
