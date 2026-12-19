# ============================================================
# Backend 多阶段构建
#   Stage 1 (builder)：Maven 3.9 + JDK 17 编译
#   Stage 2 (runtime)：eclipse-temurin:17-jre-alpine 运行
# 产物：独立 Spring Boot fat jar
# ============================================================

# ----- Stage 1: 构建 -----
FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

# 1. 先把 pom.xml 和 mvnw 单独 COPY 进来下载依赖（利用 Docker 缓存层）
#    只有 pom 变动才会重下依赖，src 变动不触发重下
COPY backend/pom.xml                      ./pom.xml
COPY backend/.mvn                         ./.mvn
COPY backend/mvnw                         ./mvnw
COPY backend/mvnw.cmd                     ./mvnw.cmd

# 使用项目自带的 Maven Wrapper，避免与镜像内置 Maven 版本不兼容
RUN chmod +x mvnw && ./mvnw -B -ntp -q dependency:go-offline || true

# 2. 再 COPY 源码开始真正编译（这一步才会 invalidate 缓存）
COPY backend/src                          ./src
COPY backend/config                       ./config

# -B batch / -ntp 禁止彩色进度条 / -DskipTests 跳过单元测试（Docker 构建加速）
RUN ./mvnw -B -ntp -DskipTests clean package

# 3. 把构建产物定位出来（Spring Boot 打包后 target/*.jar）
RUN mkdir -p /out && cp target/*.jar /out/app.jar

# ----- Stage 2: 运行 -----
FROM eclipse-temurin:17-jre-alpine AS runtime

WORKDIR /app

# 时区 / healthcheck curl / 非 root 用户
RUN apk add --no-cache curl tzdata \
    && ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone \
    && addgroup -S app && adduser -S app -G app \
    && mkdir -p /data/chat-files /data/chat-chunks /tmp/spring \
    && chown -R app:app /app /data

ENV TZ=Asia/Shanghai \
    # 允许 JVM 基于容器内存自动堆大小（Cgroup v2 已支持）
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.awt.headless=true"

# 复制 jar（只有 jar 一个文件，Alpine 层极小）
COPY --from=builder --chown=app:app /out/app.jar ./app.jar

USER app

# 8080 与 application.yml 中的 server.port 保持一致
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
