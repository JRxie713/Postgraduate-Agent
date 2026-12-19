# ============================================================
# Nginx + Frontend 多阶段构建
#   Stage 1 (frontend-builder)：Node 20-alpine 构建 Vue3 + Vite 产物
#   Stage 2 (nginx)：Nginx 1.27-alpine 托管静态资源 + 反向代理后端
# 亮点：前后端分离 + 动静分离 + 负载均衡，一个容器承载前端全部能力
# ============================================================

# ----- Stage 1: 构建前端 -----
FROM node:20-alpine AS frontend-builder

WORKDIR /build

# 利用 Docker 缓存层：package.json 先单独 COPY 安装依赖
COPY frontend/package.json      ./package.json
COPY frontend/package-lock.json ./package-lock.json*   ./
COPY frontend/tsconfig*.json    ./

# pnpm 有更严格的 lockfile，项目用 npm 就用 npm ci
RUN if [ -f package-lock.json ]; then \
        npm ci --no-audit --no-fund; \
    else \
        npm install --no-audit --no-fund; \
    fi

# 再 COPY 源码（src 变动才会 invalidate 缓存）
COPY frontend/ ./

# 生产构建
RUN npm run build

# ----- Stage 2: Nginx 运行 -----
FROM nginx:1.27-alpine AS nginx

# 时区
ENV TZ=Asia/Shanghai
RUN apk add --no-cache tzdata && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# 1. 拷贝前端构建产物到 Nginx 标准静态目录
COPY --from=frontend-builder /build/dist /usr/share/nginx/html

# 2. 拷贝自定义 nginx.conf（覆盖默认）
COPY deploy/nginx/nginx.conf /etc/nginx/nginx.conf

# 3. 给非 root 运行用户预留上传目录权限（如果以后要把 /mock-uploads 落本地）
RUN mkdir -p /var/cache/nginx /var/log/nginx \
    && touch /var/run/nginx.pid \
    && chown -R nginx:nginx /var/cache/nginx /var/log/nginx /var/run/nginx.pid /usr/share/nginx/html

EXPOSE 80

# Nginx 前台运行（容器必需）
CMD ["nginx", "-g", "daemon off;"]
