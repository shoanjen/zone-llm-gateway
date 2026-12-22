#!/usr/bin/env bash
# start.sh — 启动 zone-llm-gateway（通用化：凭据文件解析序 → profile/JVM 参数透传；批 1 开源适配）
# 凭据文件解析序：环境变量 ENV_FILE → 项目根 .env → 上级目录 .env（工作区共享凭据约定）
# 运行环境：SPRING_PROFILES_ACTIVE（缺省 dev）；JVM 参数：JAVA_OPTS；端口：SERVER_PORT
# 控制台随 jar：先 cd web && pnpm build，再以 -Pconsole 打包（见 docs/部署指南.md）
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

# 凭据文件：ENV_FILE 显式指定优先，其次项目根，最后上级目录（工作区共享凭据）
if [ -n "${ENV_FILE:-}" ] && [ -f "${ENV_FILE}" ]; then
  ROOT_ENV="${ENV_FILE}"
elif [ -f "$PROJECT_DIR/.env" ]; then
  ROOT_ENV="$PROJECT_DIR/.env"
elif [ -f "$(dirname "$PROJECT_DIR")/.env" ]; then
  ROOT_ENV="$(dirname "$PROJECT_DIR")/.env"
else
  ROOT_ENV=""
fi

if [ -n "$ROOT_ENV" ]; then
  set -a
  # shellcheck disable=SC1090
  source "$ROOT_ENV"
  set +a
  echo "✅ 已加载凭据文件 ${ROOT_ENV} （上游厂商 Key 等环境变量可见）"
else
  echo "⚠️ 未找到凭据文件（ENV_FILE / 项目根 .env / 上级目录 .env），上游凭据将不可用，渠道标记待配置"
fi

PROFILE="${SPRING_PROFILES_ACTIVE:-dev}"

cd "$PROJECT_DIR/server"
if [ "$PROFILE" = "dev" ]; then
  # Nacos 为可选能力（dev 声明地址；不可达走本地兜底白名单，不阻塞启动）
  if (echo > /dev/tcp/127.0.0.1/8848) 2>/dev/null; then
    echo "✅ Nacos 配置中心可用（127.0.0.1:8848），动态配置生效"
  else
    echo "⚠️ Nacos 配置中心不可达（127.0.0.1:8848）——应用以本地兜底配置启动（infra/nacos-compose.yaml 可拉起容器）"
  fi
fi
echo "📦 构建 zone-llm-gateway-bootstrap（profile: ${PROFILE}）..."
mvn -q -pl zone-llm-gateway-bootstrap -am clean package -DskipTests  # clean 防 maven 增量跳过 fat jar 重建（嵌套模块变更被无视）

JAR=$(ls -t "$PROJECT_DIR"/server/zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-*.jar 2>/dev/null | grep -v '\.original' | head -1)
if [ -z "${JAR}" ]; then
  echo "❌ 未找到可执行 jar"
  exit 1
fi

# 工作目录 = 项目根：dev/test 文件版日志出口的 logs/zone-llm-gateway.jsonl 落点（采集契约路径）
cd "$PROJECT_DIR"

echo "🚀 启动 zone-llm-gateway（端口 ${SERVER_PORT:-8215}，profile: ${PROFILE}）..."
# env-file：厂商 API Key 直写与凭据回退读取的目标（design D7；仅当凭据文件存在时启用）
if [ -n "$ROOT_ENV" ]; then
  # shellcheck disable=SC2086
  exec java ${JAVA_OPTS:-} -jar "$JAR" --spring.profiles.active="$PROFILE" ${SERVER_PORT:+--server.port="$SERVER_PORT"} --llm-gateway.env-file="$ROOT_ENV"
else
  # shellcheck disable=SC2086
  exec java ${JAVA_OPTS:-} -jar "$JAR" --spring.profiles.active="$PROFILE" ${SERVER_PORT:+--server.port="$SERVER_PORT"}
fi
