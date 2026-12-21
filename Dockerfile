# 三段构建（批 1 开源适配）：前端 → 后端（-Pconsole 带控制台）→ 非 root 运行层
# 布局镜像仓库结构（server/ 与 web/ 同级），console profile 的 ../../web/dist 路径因此成立。
# 全经典指令、不声明 BuildKit syntax 前端——构建无需额外拉取 docker/dockerfile 镜像（批 1 实证：死镜像源下 syntax 行直接断构建）。
# 构建：docker build -t zone-llm-gateway .

# ---- 1. 前端构建 ----
FROM node:22-alpine AS web-builder
WORKDIR /build/web
COPY web/package.json web/pnpm-lock.yaml ./
RUN corepack enable && pnpm install --frozen-lockfile
COPY web/ ./
RUN pnpm build

# ---- 2. 后端构建（控制台随 jar）----
# suite 构件解析自 https://shoanjen.github.io/zone-middleware-support/maven-repo（server/pom.xml 声明）
FROM maven:3.9-eclipse-temurin-21 AS server-builder
WORKDIR /build
COPY server/ ./server/
COPY --from=web-builder /build/web/dist ./web/dist
RUN cd server && mvn -B -q -pl zone-llm-gateway-bootstrap -am clean package -Pconsole -DskipTests

# ---- 3. 运行层（非 root）----
FROM eclipse-temurin:21-jre-jammy
RUN useradd --system --uid 1001 --create-home gateway
WORKDIR /app
COPY --from=server-builder /build/server/zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-1.1.0.jar app.jar
USER gateway
EXPOSE 8215
ENV JAVA_OPTS=""
# 容器内日志全走标准输出（logback 默认版，无需挂卷）；全部部署参数经环境变量注入
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8215/actuator/health >/dev/null 2>&1 || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
