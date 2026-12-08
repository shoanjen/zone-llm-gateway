#!/usr/bin/env bash
# start.sh — 启动 zone-llm-gateway（先加载工作区根 .env，再打包并运行 bootstrap 模块）
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ROOT_ENV="$(cd "$PROJECT_DIR/.." && pwd)/.env"

if [ -f "$ROOT_ENV" ]; then
  set -a
  # shellcheck disable=SC1090
  source "$ROOT_ENV"
  set +a
  echo "✅ 已加载工作区根 .env（ZHIPU/SILICONFLOW/DEEPSEEK 凭据可见）"
else
  echo "⚠️ 未找到工作区根 .env（$ROOT_ENV），上游凭据将不可用，渠道标记待配置"
fi

cd "$PROJECT_DIR/server"
# Nacos 配置中心可用性提示（spring.config.import=optional：不可达不阻塞启动，走本地兜底白名单）
if (echo > /dev/tcp/127.0.0.1/8848) 2>/dev/null; then
  echo "✅ Nacos 配置中心可用（127.0.0.1:8848），动态配置生效"
else
  echo "⚠️ Nacos 配置中心不可达（127.0.0.1:8848）——应用将以本地兜底配置启动（infra/nacos-compose.yaml 可拉起容器）"
fi
echo "📦 构建 zone-llm-gateway-bootstrap..."
mvn -q -pl zone-llm-gateway-bootstrap -am clean package -DskipTests  # clean 防 maven 增量跳过 fat jar（嵌套模块变更被无视）

JAR=$(ls -t "$PROJECT_DIR"/server/zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-*.jar 2>/dev/null | grep -v '\.original' | head -1)
if [ -z "${JAR}" ]; then
  echo "❌ 未找到可执行 jar"
  exit 1
fi

# 工作目录 = 项目根：结构化发射文件 logs/zone-llm-gateway.jsonl
# 落平台契约路径（Vector glob ~/Projects/*/logs/*.jsonl 采集；诊断 .log 同目录）
cd "$PROJECT_DIR"

echo "🚀 启动 zone-llm-gateway（server:8215）..."
# env-file：厂商 API Key 直写与凭据回退读取的目标（design D7；仅当根 .env 存在时启用）
if [ -f "$ROOT_ENV" ]; then
  exec java -jar "$JAR" --llm-gateway.env-file="$ROOT_ENV"
else
  exec java -jar "$JAR"
fi
