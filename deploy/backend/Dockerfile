# ============================================================
# Backend 多阶段构建
#   Stage 1 (builder)：Maven 3.9 + JDK 17 编译
#   Stage 2 (runtime)：eclipse-temurin:17-jre-alpine 运行
#
#   真实 AI 配置通过 --build-arg 打进镜像 ENV：
#     docker build -f deploy/backend/Dockerfile \
#       --build-arg DEEPSEEK_API_KEY=sk-xxx \
#       --build-arg DEEPSEEK_MODEL=deepseek-chat \
#       -t pa-backend:latest .
#
#   对方拿到 tar 后零配置调真实 AI。
# ============================================================

# ----- Stage 1: 构建 -----
FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

COPY backend/pom.xml                      ./pom.xml
COPY backend/.mvn                         ./.mvn
COPY backend/mvnw                         ./mvnw
COPY backend/mvnw.cmd                     ./mvnw.cmd

RUN chmod +x mvnw && ./mvnw -B -ntp -q dependency:go-offline || true

COPY backend/src                          ./src
COPY backend/config                       ./config

RUN ./mvnw -B -ntp -Dmaven.test.skip=true clean package

RUN mkdir -p /out && cp target/*.jar /out/app.jar

# ----- Stage 2: 运行 -----
FROM eclipse-temurin:17-jre-alpine AS runtime

WORKDIR /app

# 接收构建时传入的真实 AI 配置，打进镜像 ENV
ARG DEEPSEEK_API_KEY=
ARG DEEPSEEK_BASE_URL=https://api.deepseek.com
ARG DEEPSEEK_MODEL=deepseek-chat

RUN apk add --no-cache curl tzdata \
    && ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone \
    && addgroup -S app && adduser -S app -G app \
    && mkdir -p /data/chat-files /data/chat-chunks /tmp/spring \
    && chown -R app:app /app /data

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.awt.headless=true" \
    # 真实 AI：key 通过 --build-arg 传入，对方零配置
    DEEPSEEK_API_KEY=${DEEPSEEK_API_KEY} \
    DEEPSEEK_BASE_URL=${DEEPSEEK_BASE_URL} \
    DEEPSEEK_MODEL=${DEEPSEEK_MODEL}

COPY --from=builder --chown=app:app /out/app.jar ./app.jar

# 把 compose 文件也打进镜像，对方可以 docker run --rm pa-backend cat /compose/docker-compose.yml
RUN mkdir -p /compose
COPY docker-compose.release.yml /compose/docker-compose.yml

USER app

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
