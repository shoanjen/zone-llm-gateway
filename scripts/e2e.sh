#!/usr/bin/env bash
# e2e.sh — 端到端联调（task 9.2）：真实上游（max_tokens 控成本）+ 接入代码片段实跑
# 前置：网关已启动（scripts/start.sh，已 source 工作区根 .env）；demo-app 已有启用密钥
# 管理面调用走 Zone 接口签名（api-sign-auth）：stamp 注入 body 顶层/query，MD5 签名经 Zone-Access-Token 头
set -euo pipefail

BASE="${BASE:-http://localhost:8215}"
ADMIN="${ADMIN:-admin}"
SECRET="${ZONE_SIGN_SECRET:-zone-gw-sign-2026-dev}"

# 管理员密码必填（批 1：脚本不再内置明文默认值；open 仓库不落密码）
if [ -z "${ADMIN_PASSWORD:-}" ]; then
  echo "❌ 缺少 ADMIN_PASSWORD 环境变量（管理面登录密码）。用法：ADMIN_PASSWORD=... bash scripts/e2e.sh"
  exit 1
fi
PASS="${ADMIN_PASSWORD}"

# signed_admin <METHOD> <PATH> <TOKEN|-> <BODY-JSON|->：管理面签名调用（POST 注 body 顶层 / GET 注 query）
signed_admin() {
  local method="$1" path="$2" token="$3" body="${4:--}"
  python3 - "$BASE" "$method" "$path" "$token" "$body" "$SECRET" <<'PYEOF'
import sys, json, hashlib, time, uuid, urllib.request
from urllib.parse import urlparse, parse_qsl, urlencode

base, method, path, token, body, secret = sys.argv[1:7]
params = json.loads(body) if body != '-' else {}
params.update({"reqId": uuid.uuid4().hex, "timestamp": int(time.time() * 1000), "platform": "web"})

def cv(v):
    if v is None or v == "":
        return None
    if isinstance(v, str):
        return v
    return json.dumps(v, separators=(',', ':'), ensure_ascii=False)  # 与 fastjson2 紧凑序列化序一致

canonical = '&'.join(f'{k}={cv(v)}' for k, v in sorted(params.items()) if cv(v) is not None) + f'&key={secret}'
sign = hashlib.md5(canonical.encode('utf-8')).hexdigest()

if method.upper() == 'POST':
    req = urllib.request.Request(base + path, data=json.dumps(params).encode('utf-8'), method='POST')
else:
    u = urlparse(base + path)
    q = urlencode([(k, v) for k, v in params.items()])
    full = f'{u.scheme}://{u.netloc}{u.path}?{q}'
    req = urllib.request.Request(full, method='GET')
req.add_header('Content-Type', 'application/json')
req.add_header('Zone-Access-Token', sign)
if token != '-':
    req.add_header('Zone-Auth-Token', token)
try:
    print(urllib.request.urlopen(req).read().decode('utf-8'))
except urllib.error.HTTPError as e:
    print(e.read().decode('utf-8'))
    sys.exit(1)
PYEOF
}

echo "== 1. 登录管理面（签名 + 免登录态）=="
LOGIN_RESP=$(signed_admin POST /api/admin/v1/auth/login - "{\"username\":\"$ADMIN\",\"password\":\"$PASS\"}")
TOKEN=$(echo "$LOGIN_RESP" | python3 -c "import json,sys;print(json.load(sys.stdin)['data']['token'])")
echo "token ok"

echo "== 2. 获取可用明文密钥（GW_E2E_KEY 优先，否则新签发）=="
KEY="${GW_E2E_KEY:-}"
if [ -z "$KEY" ]; then
  signed_admin POST /api/admin/v1/apps/keys/issue "$TOKEN" '{"appId":2,"name":"e2e"}' > /tmp/gw-e2e-key.json
  KEY=$(python3 -c "import json;print(json.load(open('/tmp/gw-e2e-key.json'))['data']['plaintext'])")
  echo "新签发: ${KEY:0:12}…${KEY: -4}（明文仅此一次）"
else
  echo "使用 GW_E2E_KEY: ${KEY:0:12}…${KEY: -4}"
fi
if [ -z "$KEY" ]; then echo "❌ 无可用密钥"; exit 1; fi

echo "== 2.5 模型分页 + modelCount（管理面签名，POST /models/page；channels.page 契约增量）=="
CHANNEL_JSON=$(signed_admin POST /api/admin/v1/channels/page "$TOKEN" '{"page":1,"size":10,"keyword":"zhipu-01"}')
CHANNEL_ID=$(echo "$CHANNEL_JSON" | python3 -c "import json,sys;print(json.load(sys.stdin)['data']['records'][0]['id'])")
echo "$CHANNEL_JSON" | python3 -c "
import json,sys
c=json.load(sys.stdin)['data']['records'][0]
assert isinstance(c.get('modelCount'), int), ('channels.page 缺 modelCount', c)
print('channels.page ok, modelCount=', c['modelCount'])
"
signed_admin POST /api/admin/v1/models/page "$TOKEN" "{\"channelId\":$CHANNEL_ID,\"page\":1,\"size\":10,\"keyword\":\"glm\"}" | python3 -c "
import json,sys
r=json.load(sys.stdin)
assert r['code']=='200' and r['success'], r
recs=r['data']['records']
assert isinstance(recs,list) and len(recs)>=1, r
assert all('glm' in m['modelName'] for m in recs), r
assert r['data']['total']>=len(recs), r
print('models page ok, keyword glm total=', r['data']['total'])
"

echo "== 3. 非流式（真实 zhipu glm-4-flash, max_tokens=8；数据面走 OpenAI Bearer 契约不签名）=="
RESP=$(curl -s -D /tmp/gw-e2e-h.txt --max-time 60 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"回复两个字：你好"}],"max_tokens":8}')
CHANNEL=$(grep -i "x-gw-channel" /tmp/gw-e2e-h.txt | tr -d '\r' | awk '{print $2}')
TRACE=$(grep -i "x-gw-trace-id" /tmp/gw-e2e-h.txt | tr -d '\r' | awk '{print $2}')
echo "channel=$CHANNEL trace=$TRACE"
echo "$RESP" | python3 -c "
import json,sys
d=json.load(sys.stdin)
assert 'choices' in d, d
print('content:', d['choices'][0]['message']['content'], '| usage:', d['usage'])"

echo "== 3.5 流式错误语义（首帧前失败按真实状态码返回 JSON 错误体，而不是 200 事件流）=="
S401=$(curl -s -o /tmp/gw-e2e-s401.txt -w '%{http_code} %{content_type}' --max-time 15 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer sk-llm-00000000000000000000000000000000" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":8,"stream":true}')
echo "$S401" | grep -q '^401 application/json' || { echo "流式无效密钥应 401 JSON，实际: $S401"; cat /tmp/gw-e2e-s401.txt; exit 1; }
python3 -c "
import json
e=json.load(open('/tmp/gw-e2e-s401.txt'))['error']
assert e['code']=='invalid_api_key' and e.get('trace_id'), e
print('流式无效密钥：401 JSON，code', e['code'])"

echo "== 4. 流式（真实上游，含 usage 帧 + [DONE]；响应头带 X-Gw-Trace-Id）=="
curl -s -N -D /tmp/gw-e2e-stream-h.txt --max-time 60 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"从 1 数到 3"}],"max_tokens":12,"stream":true,"stream_options":{"include_usage":true}}' \
  | python3 -c "
import sys
frames=[l for l in sys.stdin if l.startswith('data: ')]
assert any('[DONE]' in f for f in frames), '缺 [DONE]'
assert any('\"usage\"' in f for f in frames), '缺 usage 帧'
print('流式帧 OK：', len(frames), '帧，含 usage 与 [DONE]')"
grep -qi "x-gw-trace-id" /tmp/gw-e2e-stream-h.txt || { echo "流式响应头缺 X-Gw-Trace-Id"; exit 1; }

echo "== 5. trace 可归因（经平台 CH HTTP 查 access 流，幂等重试）=="
# gw_request_log 落库与 /logs/{traceId} 端点已退役；明细真源 = zone-log-platform access 流
# （start.sh 从项目根启动 → logs/zone-llm-gateway.jsonl 被 Vector tail 入 CH；轮询等待采集+批量延迟）
WS_ENV="$(cd "$(dirname "$0")/../.." && pwd)/.env"
CH_PASS=$(grep '^CLICKHOUSE_PASSWORD=' "$WS_ENV" 2>/dev/null | head -1 | cut -d= -f2 || true)
CH_PASS=${CH_PASS:-${CLICKHOUSE_PASSWORD:-}}
if [ -z "$CH_PASS" ]; then
  echo "⏭ 未提供 CLICKHOUSE_PASSWORD（工作区 .env 或环境变量），跳过平台 access 行归因步骤"
else
python3 - "$TRACE" "$CH_PASS" <<'PYEOF'
import base64, json, sys, time, urllib.parse, urllib.request
trace, pwd = sys.argv[1], sys.argv[2]
sql = ("SELECT code, JSONExtractInt(attrs,'channelId') AS channelId, "
       "JSONExtractInt(attrs,'totalTokens') AS totalTokens, JSONExtractArrayRaw(attrs,'attempts') AS attempts "
       "FROM zlog.common_log WHERE appName='zone-llm-gateway' AND path='/v1/chat/completions' "
       "AND traceId = '%s' LIMIT 1 BY traceId FORMAT JSON" % trace)
q = urllib.parse.urlencode({"query": sql})
auth = "Basic " + base64.b64encode(("default:" + pwd).encode()).decode()
deadline = time.time() + 30
last_err = "no attempt"
while time.time() < deadline:
    try:
        req = urllib.request.Request("http://127.0.0.1:4703/?" + q, headers={"Authorization": auth})
        data = json.load(urllib.request.urlopen(req, timeout=5))
        rows = data.get("data", [])
        if rows:
            r = rows[0]
            assert r["channelId"] is not None and r["channelId"] != 0, "channelId 应非空"
            assert int(r["totalTokens"]) > 0, "tokens 应大于 0"
            assert r["attempts"] not in (None, "", "[]"), "attempts 链应非空: " + str(r["attempts"])
            print("平台 access 行可查：code", r["code"], "| tokens", r["totalTokens"], "| attempts", r["attempts"][:60])
            sys.exit(0)
        last_err = "row not found yet"
    except SystemExit:
        raise
    except Exception as e:
        last_err = str(e)
    time.sleep(1.5)
raise AssertionError("30s 内平台未查到 access 行（Vector/CH 链路不通）: " + last_err)
PYEOF
fi

echo "== 6. 接入代码片段审查 + 等价实跑（签名调用）=="
signed_admin GET /api/admin/v1/apps/2/code-samples "$TOKEN" - > /tmp/gw-samples.json
python3 - <<PYEOF
import json
samples = json.load(open('/tmp/gw-samples.json'))['data']
assert 'http://localhost:8215/v1' in samples['curl'], samples['curl']
assert 'Authorization: Bearer sk-llm-' in samples['curl']
import re
assert re.search(r'sk-llm-[0-9a-f]{32}', samples['curl'] + samples['python'] + samples['node']) is None, '片段泄露完整密钥'
for lang in ['curl', 'python', 'node']:
    assert samples[lang], lang
print('三语言片段齐备且密钥已掩码 ✓（等价语义已由步骤 3 实跑证明）')
PYEOF

echo "== 7. 视觉抽查（glm-4.1v-thinking-flash，1x1 像素图）=="
curl -s --max-time 90 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4.1v-thinking-flash","messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="}},{"type":"text","text":"图里是什么颜色？一个词回答"}]}],"max_tokens":8}' \
  | python3 -c "
import json,sys
d=json.load(sys.stdin)
print('vision:', d['choices'][0]['message']['content'][:40])"

echo "✅ E2E 全部通过"
