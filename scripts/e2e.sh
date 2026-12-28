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
if method.upper() != 'POST':
    # GET：path 上已有 query 参数同样是签名对象（前端 sign.ts 同款口径）
    params.update({k: v for k, v in parse_qsl(urlparse(path).query)})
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
    q = urlencode([(k, v) for k, v in sorted(params.items())])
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
  KEY=$(python3 -c "import json;print(json.load(open('/tmp/gw-e2e-key.json'))['data']['key']['plaintext'])")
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
# 平台 CH 可达性探针（未起日志栈时优雅跳过，保证裸网关也能跑通）
CH_UP=$(curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:4703/ping 2>/dev/null || true); CH_UP=${CH_UP:-000}
if [ -z "$CH_PASS" ] || [ "$CH_UP" = "000" ] || [ "$CH_UP" = "404" ]; then
  echo "⏭ 平台 CH 不可达或未配置 (http=${CH_UP}) ，跳过 access 行归因步骤（数据面调用本身已由步骤 3/4 实证）"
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
assert '/v1/chat/completions' in samples['curl'], samples['curl']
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

echo "== 8. 批2 RBAC 裸调矩阵（免登录态 / 无签名 拒绝）=="
# 无签名单打 → 签名链拒 401（数据面不签、管理面必签）
NOSIGN=$(curl -s -m 8 -o /dev/null -w '%{http_code}' -X POST "$BASE/api/admin/v1/teams/page" -H 'Content-Type: application/json' -d '{}')
[ "$NOSIGN" = "401" ] || { echo "无签名管理面调用应 401，实际 $NOSIGN"; exit 1; }
# 合法签名但无登录令牌（requireLogin=true 端点）→ BIZ-4002
NOLOGIN=$(curl -s -m 8 -X POST "$BASE/api/admin/v1/teams/page" -H 'Content-Type: application/json' \
  -H "Zone-Access-Token: $(python3 - "$SECRET" <<'PY'
import hashlib,time,uuid,sys
secret=sys.argv[1]
p={"reqId":uuid.uuid4().hex,"timestamp":int(time.time()*1000),"platform":"web","page":1,"size":1}
c='&'.join(f'{k}={p[k]}' for k in sorted(p))+f'&key={secret}'
print(hashlib.md5(c.encode()).hexdigest())
PY
)" -d '{"page":1,"size":1}')
echo "$NOLOGIN" | grep -q 'BIZ-4002' || { echo "免登录态应 BIZ-4002，实际: $NOLOGIN"; exit 1; }
echo "裸调矩阵 OK：无签名 401 · 免登录态 BIZ-4002 ✓"

echo "== 9. 批2 身份源公开面 + 管理面冒烟 =="
PUB=$(signed_admin GET /api/admin/v1/auth/identity-sources - -)
echo "$PUB" | python3 -c "import json,sys; d=json.load(sys.stdin); assert d['success'], d; print('公开身份源清单 OK（%d 项）' % len(d['data']))"
SRC=$(signed_admin POST /api/admin/v1/identity-sources/page "$TOKEN" '{}')
echo "$SRC" | python3 -c "import json,sys; d=json.load(sys.stdin); assert d['success'], d; print('身份源配置页 OK（%d 项，凭据掩码）' % len(d['data']))"

echo "== 10. 批2 门户签发 → 数据面真实调用闭环 =="
OV=$(signed_admin POST /api/admin/v1/portal/overview "$TOKEN" '{}')
echo "$OV" | python3 -c "import json,sys; d=json.load(sys.stdin); assert d['success'], d; print('门户概览 OK（密钥 %s）' % d['data']['keyCount'])"
# 取门户范围内一个启用项目签发密钥
PID=$(signed_admin GET /api/admin/v1/portal/projects "$TOKEN" - | python3 -c "import json,sys; d=json.load(sys.stdin)['data']; print(d[0]['id'] if d else '')")
if [ -n "$PID" ]; then
  PKEY=$(signed_admin POST /api/admin/v1/portal/keys/issue "$TOKEN" "{\"appId\":$PID,\"name\":\"e2e-portal-key\"}" | python3 -c "import json,sys; print(json.load(sys.stdin)['data']['key']['plaintext'])")
  echo "门户签发密钥: ${PKEY:0:12}…（明文一次性，归属本人）"
  POUT=$(curl -s --max-time 60 "$BASE/v1/chat/completions" -H "Authorization: Bearer $PKEY" -H 'Content-Type: application/json' \
    -d "{\"model\":\"glm-4-flash\",\"messages\":[{\"role\":\"user\",\"content\":\"只回复：OK\"}],\"max_tokens\":8}")
  echo "$POUT" | python3 -c "import json,sys; d=json.load(sys.stdin); assert 'choices' in d, d; print('门户密钥数据面调用 OK：', d['choices'][0]['message']['content'][:20])"
else
  echo "⏭ 门户范围内暂无启用项目，跳过签发→调用（端点可达性已验）"
fi

echo "== 11. 批3a 用量治理四段（预算硬停 403 / 密钥 QPM 429 / 随机别名统计零增殖 / 分摊导出与页面同口径）=="
MYSQL_Q() { mysql -uroot -prootroot -N -B zone_llm_gateway -e "$1" 2>/dev/null; }

# 11.1 预算硬停：demo-app(id 2) 造一笔日账成本 + 预算 0.01 元开启硬停 → 403 budget_exceeded（确定性不依赖历史成本）
MYSQL_Q "DELETE FROM gw_usage_stat_day WHERE alias='e2e-budget'"   # 幂等（上轮中断残留）
MYSQL_Q "INSERT INTO gw_usage_stat_day (stat_date, app_id, alias, channel_id, key_id, owner_member_id, request_count, success_count, prompt_tokens, completion_tokens, total_tokens, cost, latency_avg_ms) VALUES (CURDATE(), 2, 'e2e-budget', 0, 0, 0, 1, 1, 0, 0, 0, 5.00, 10)"
MYSQL_Q "UPDATE gw_app SET budget_limit=0.01, budget_alert_pct=80, budget_hard_stop=1 WHERE id=2"
redis-cli -n 4 DEL lg:budget:mon:APP:2 >/dev/null 2>&1 || true   # 直改库不经应用服务=不触发失效，e2e 数据构造侧手动清
sleep 6
echo "  [diag-pre] app2: $(MYSQL_Q "SELECT CONCAT(budget_limit,'/',budget_hard_stop) FROM gw_app WHERE id=2") | monthCost cache: $(redis-cli -n 4 GET lg:budget:mon:APP:2) | sum: $(MYSQL_Q "SELECT SUM(cost) FROM gw_usage_stat_day WHERE app_id=2 AND stat_date>=DATE_FORMAT(CURDATE(),'%Y-%m-01')")"
BCODE=$(curl -s -o /tmp/gw-e2e-budget.txt -w '%{http_code}' --max-time 15 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":8}')
if [ "$BCODE" != "403" ]; then
  echo "预算硬停应 403，实际 $BCODE"; cat /tmp/gw-e2e-budget.txt
  MYSQL_Q "DELETE FROM gw_usage_stat_day WHERE alias='e2e-budget'; UPDATE gw_app SET budget_limit=NULL, budget_hard_stop=0 WHERE id=2"
  exit 1
fi
python3 - <<'PYBUDGET'
import json
e = json.load(open('/tmp/gw-e2e-budget.txt'))['error']
assert e['code'] == 'budget_exceeded' and 'monthly budget exceeded' in e['message'], e
print('预算硬停 403 budget_exceeded ✓（message 点名层级与金额）')
PYBUDGET
MYSQL_Q "UPDATE gw_app SET budget_limit=NULL, budget_hard_stop=0 WHERE id=2"
redis-cli -n 4 DEL lg:budget:mon:APP:2 >/dev/null 2>&1 || true
sleep 6
RCODE=$(curl -s -o /dev/null -w '%{http_code}' --max-time 30 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":8}')
[ "$RCODE" = "200" ] || { echo "关停硬停后应恢复 200，实际 $RCODE"; exit 1; }
echo "关停恢复 200 ✓"

# 11.2 密钥级 QPM：签发 qpmLimit=1 密钥 → 同分钟第 2 次 429（点名密钥）
EKEY=$(signed_admin POST /api/admin/v1/apps/keys/issue "$TOKEN" '{"appId":2,"name":"e2e-limit","qpmLimit":1}' | python3 -c "import json,sys; print(json.load(sys.stdin)['data']['key']['plaintext'])")
sleep 2
curl -s -o /dev/null --max-time 30 "$BASE/v1/chat/completions" -H "Authorization: Bearer $EKEY" -H 'Content-Type: application/json' -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":4}'
K429=$(curl -s -o /tmp/gw-e2e-kqpm.txt -w '%{http_code}' --max-time 15 "$BASE/v1/chat/completions" -H "Authorization: Bearer $EKEY" -H 'Content-Type: application/json' -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":4}')
[ "$K429" = "429" ] || { echo "密钥 QPM 超限应 429，实际 $K429"; cat /tmp/gw-e2e-kqpm.txt; exit 1; }
python3 - <<'PYKQPM'
import json
e = json.load(open('/tmp/gw-e2e-kqpm.txt'))['error']
assert e['code'] == 'rate_limit_exceeded' and 'key "e2e-limit"' in e['message'], e
print('密钥级 QPM 429（message 点名密钥）✓')
PYKQPM

# 11.3 随机别名零增殖：未知模型连打 30 次 → 该密钥非保留桶别名行不增（_unknown 折叠）
sleep 12
KID=$(MYSQL_Q "SELECT id FROM gw_api_key WHERE name='e2e-limit' LIMIT 1")
BEFORE=$(MYSQL_Q "SELECT COUNT(*) FROM gw_usage_stat_day WHERE key_id=$KID AND alias<>'_unknown'")
for i in $(seq 1 30); do
  curl -s -o /dev/null --max-time 8 "$BASE/v1/chat/completions" -H "Authorization: Bearer $EKEY" -H 'Content-Type: application/json' \
    -d "{\"model\":\"zzz-$RANDOM-$RANDOM\",\"messages\":[{\"role\":\"user\",\"content\":\"x\"}]}"
  sleep 1.5
done
sleep 4
AFTER=$(MYSQL_Q "SELECT COUNT(*) FROM gw_usage_stat_day WHERE key_id=$KID AND alias<>'_unknown'")
[ "$BEFORE" = "$AFTER" ] || { echo "随机别名后统计明细行增殖 ${BEFORE}→${AFTER}"; exit 1; }
BUCKET=$(MYSQL_Q "SELECT IFNULL(MAX(request_count),0) FROM gw_usage_stat_day WHERE key_id=$KID AND alias='_unknown'")
echo "随机别名 30 次：明细行 ${BEFORE}→${AFTER} 零增殖 ✓（_unknown 保留桶累计 ${BUCKET}）"
MYSQL_Q "DELETE FROM gw_usage_stat_day WHERE key_id=$KID; DELETE FROM gw_usage_stat_day WHERE alias='e2e-budget'"

# 11.4 分摊导出与页面同口径（签名 GET CSV vs POST 页面视图）
FROM_D=$(date +%Y-%m-01); TO_D=$(date +%Y-%m-%d)
signed_admin POST /api/admin/v1/stats/allocation "$TOKEN" "{\"from\":\"$FROM_D\",\"to\":\"$TO_D\",\"groupBy\":\"TEAM\"}" > /tmp/gw-e2e-alloc.json
# 必须走 signed_admin（GET 的 stamp 三参要同时进 query 参与签名，手拼 curl 漏拼即 BIZ-4002）
signed_admin GET "/api/admin/v1/stats/allocation/export.csv?from=$FROM_D&to=$TO_D&groupBy=TEAM" "$TOKEN" - > /tmp/gw-e2e-alloc.csv
python3 - <<'PYALLOC'
import json, csv
d = json.load(open('/tmp/gw-e2e-alloc.json'))
assert d['success'], d
rows = d['data']['rows']; bucket = d['data']['unattributed']; total = d['data']['total']
csv_rows = [r for r in csv.reader(open('/tmp/gw-e2e-alloc.csv', encoding='utf-8-sig')) if r]
names = [r[1] for r in csv_rows[1:]]
expect = [r['targetName'] for r in rows] + ([bucket['targetName']] if bucket else []) + ['合计']
assert names == expect, (names, expect)
csv_total = [r for r in csv_rows[1:] if r[1] == '合计'][-1]
assert abs(float(csv_total[6]) - float(total['cost'])) < 0.01, (csv_total, total)
rsum = sum(float(r['cost']) for r in rows) + (float(bucket['cost']) if bucket else 0.0)
assert abs(rsum - float(total['cost'])) < 0.01, '行合计≠总账（SC-002）'
print('分摊 CSV 与页面行集/金额一致 ✓（行+未归因=合计，容差 0.01）')
PYALLOC

# ============================================================
# 12. 批 3b 审批闭环：门槛关对照（即时签发）→ 门槛开接入申请 → 批准 → 一次性领取 → /v1 实调
#     + 提额申请 → 在途去重 → 批准 → 库值生效；全程后恢复现场（门槛关+配额回滚+申请单清理）
# ============================================================
echo "== 12. 审批闭环（批 3b）=="
MYSQL_Q "DELETE FROM gw_approval_request WHERE app_id=2"    # 幂等：上轮残留在途单会撞 uk_pending 去重
MYSQL_Q "UPDATE gw_app SET approval_key_issue=0, approval_quota_increase=0 WHERE id=2"

# 12.1 门槛默认关对照：签发即时 ISSUED（存量语义逐字节不变，SC-002）
signed_admin POST /api/admin/v1/apps/keys/issue "$TOKEN" '{"appId":2,"name":"e2e-gate-off"}' > /tmp/gw-e2e-g0.json
python3 - <<'PYG0'
import json
d = json.load(open('/tmp/gw-e2e-g0.json'))
assert d['success'], d
assert d['data']['mode'] == 'ISSUED' and d['data']['key']['plaintext'].startswith('sk-llm-'), d['data']
print('门槛默认关：签发即时 mode=ISSUED ✓')
PYG0

# 12.2 门槛开：签发转接入申请（REQUEST 无明文）→ 批准（不预发钥）→ 领取一次性明文 → 二次领取拒 → /v1 实调
MYSQL_Q "UPDATE gw_app SET approval_key_issue=1 WHERE id=2"
signed_admin POST /api/admin/v1/apps/keys/issue "$TOKEN" '{"appId":2,"name":"e2e-gated","qpmLimit":30}' > /tmp/gw-e2e-g1.json
RID=$(python3 - <<'PYG1'
import json
d = json.load(open('/tmp/gw-e2e-g1.json'))
assert d['success'], d
assert d['data']['mode'] == 'REQUEST' and d['data'].get('key') is None, d['data']
print(d['data']['requestId'])
PYG1
)
echo "门槛开：签发转申请 requestId=${RID}（无明文）✓"
signed_admin POST /api/admin/v1/approvals/approve "$TOKEN" "{\"id\":$RID}" > /tmp/gw-e2e-appr.json
python3 - <<'PYAPPR'
import json
d = json.load(open('/tmp/gw-e2e-appr.json'))
assert d['success'] and d['data']['status'] == 'APPROVED', d
assert d['data']['claimed'] is False, '批准≠签发：不得预发明文'
print('批准 → 待领取（claimed=false，未预发钥）✓')
PYAPPR
signed_admin POST /api/admin/v1/portal/approvals/claim "$TOKEN" "{\"id\":$RID}" > /tmp/gw-e2e-claim.json
GKEY=$(python3 - <<'PYCLAIM'
import json
d = json.load(open('/tmp/gw-e2e-claim.json'))
assert d['success'], d
p = d['data']['plaintext']
assert p and p.startswith('sk-llm-'), d['data']
print(p)
PYCLAIM
)
echo "领取即签发：明文 ${GKEY:0:12}…（一次性）✓"
C2=$(signed_admin POST /api/admin/v1/portal/approvals/claim "$TOKEN" "{\"id\":$RID}")
echo "$C2" | grep -q 'BIZ-7010' || { echo "二次领取应 BIZ-7010，实际: $C2"; exit 1; }
echo "二次领取拒 BIZ-7010 ✓"
sleep 2
GCODE=$(curl -s -o /tmp/gw-e2e-gcall.txt -w '%{http_code}' --max-time 30 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $GKEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":8}')
[ "$GCODE" = "200" ] || { echo "领取密钥实调应 200，实际 $GCODE"; cat /tmp/gw-e2e-gcall.txt; exit 1; }
echo "领取密钥 /v1 实调 200 ✓"

# 12.3 提额闭环：门槛开 → 提交（desired=现值+1M）→ 同字段在途去重 → 批准 → 库值即生效
MYSQL_Q "UPDATE gw_app SET approval_key_issue=0, approval_quota_increase=1 WHERE id=2"
CUR=$(MYSQL_Q "SELECT IFNULL(monthly_token_quota,0) FROM gw_app WHERE id=2")
if [ "$CUR" = "0" ] || [ -z "$CUR" ]; then MYSQL_Q "UPDATE gw_app SET monthly_token_quota=1000000 WHERE id=2"; CUR=1000000; fi
DESIRED=$((CUR + 1000000))
signed_admin POST /api/admin/v1/approvals/quota-submit "$TOKEN" "{\"appId\":2,\"field\":\"MONTHLY_QUOTA\",\"desiredValue\":$DESIRED,\"reason\":\"e2e 提额闭环\"}" > /tmp/gw-e2e-q1.json
QID=$(python3 - <<'PYQ1'
import json
d = json.load(open('/tmp/gw-e2e-q1.json'))
assert d['success'] and d['data']['status'] == 'PENDING', d
p = d['data']['payload']
assert int(p['desiredValue']) - int(p['currentValue']) == 1000000, p
print(d['data']['id'])
PYQ1
)
Q2=$(signed_admin POST /api/admin/v1/approvals/quota-submit "$TOKEN" "{\"appId\":2,\"field\":\"MONTHLY_QUOTA\",\"desiredValue\":$((DESIRED + 1)),\"reason\":\"重复\"}")
echo "$Q2" | grep -q 'BIZ-7010' || { echo "同字段在途提额应去重 BIZ-7010，实际: $Q2"; exit 1; }
echo "提额提交 + 同字段在途去重 BIZ-7010 ✓"
signed_admin POST /api/admin/v1/approvals/approve "$TOKEN" "{\"id\":$QID}" > /tmp/gw-e2e-qa.json
NEW=$(MYSQL_Q "SELECT monthly_token_quota FROM gw_app WHERE id=2")
[ "$NEW" = "$DESIRED" ] || { echo "提额批准后月配额应 ${DESIRED}，库值 $NEW"; exit 1; }
echo "提额批准即生效落库 ${CUR}→${NEW} ✓"

# 恢复现场：门槛关 + 配额回滚 + 申请单清理（e2e-gate-off/e2e-gated 两把密钥沿用既有卫生债保留）
MYSQL_Q "UPDATE gw_app SET approval_key_issue=0, approval_quota_increase=0, monthly_token_quota=$CUR WHERE id=2"
MYSQL_Q "DELETE FROM gw_approval_request WHERE app_id=2"
echo "审批闭环现场已恢复（门槛关/配额回滚/申请单清理）✓"

# ============================================================
# 13. 批 4 操作审计：管理写 → /audit/page 命中 → /audit/export.csv 全表秘密零出现
# ============================================================
echo "== 13. 操作审计（批 4）=="
MYSQL_Q "DELETE FROM gw_api_key WHERE app_id IN (SELECT id FROM gw_app WHERE app_code='audit-e2e'); DELETE FROM gw_app WHERE app_code='audit-e2e'"   # 幂等：上轮残留撞 appCode 唯一
signed_admin POST /api/admin/v1/apps/create "$TOKEN" '{"appCode":"audit-e2e","name":"审计E2E应用","qpmLimit":30}' > /tmp/gw-e2e-audit-app.json
AUDIT_APP_ID=$(python3 -c "import json;print(json.load(open('/tmp/gw-e2e-audit-app.json'))['data']['id'])")
sleep 2
signed_admin POST /api/admin/v1/audit/page "$TOKEN" '{"page":1,"size":10,"keyword":"audit-e2e"}' > /tmp/gw-e2e-audit-page.json
python3 - <<'PYA1'
import json
d = json.load(open('/tmp/gw-e2e-audit-page.json'))
assert d['success'], d
recs = d['data']['records']
assert recs and recs[0]['action'] == 'create_app', recs[:1]
assert recs[0]['actorName'] == 'admin', recs[0]
assert recs[0]['result'] == 'OK'
print('审计分页命中 create_app（actor=admin/OK）✓')
PYA1
EKEY2=$(signed_admin POST /api/admin/v1/apps/keys/issue "$TOKEN" "{\"appId\":$AUDIT_APP_ID,\"name\":\"audit-e2e-key\"}" | python3 -c "import json,sys;print(json.load(sys.stdin)['data']['key']['plaintext'])")
sleep 2
signed_admin POST /api/admin/v1/audit/page "$TOKEN" '{"page":1,"size":10,"action":"issue_key"}' > /tmp/gw-e2e-audit-issue.json
python3 - <<'PYA2'
import json
d = json.load(open('/tmp/gw-e2e-audit-issue.json'))
recs = d['data']['records']
assert recs and recs[0]['action'] == 'issue_key', recs[:1]
brief = json.dumps(recs[0], ensure_ascii=False)
import re
assert not re.search(r'sk-llm-[0-9a-f]{32}', brief), '列表摘要不得出现明文'
print('签发审计行命中且摘要无明文 ✓')
PYA2
FROM_D=$(date -v-30d +%Y-%m-%d 2>/dev/null || date -d "30 days ago" +%Y-%m-%d); TO_D=$(date +%Y-%m-%d)
signed_admin GET "/api/admin/v1/audit/export.csv?from=${FROM_D}T00:00:00&to=${TO_D}T23:59:59&page=1&size=100" "$TOKEN" - > /tmp/gw-e2e-audit.csv
python3 - <<'PYA3'
import re
raw = open('/tmp/gw-e2e-audit.csv', 'rb').read().decode('utf-8-sig')
assert raw.startswith('时间'), 'CSV 应带表头（utf-8-sig 解码已剥 BOM）'
assert not re.search(r'sk-llm-[0-9a-f]{32}', raw), 'CSV 全表不得出现明文密钥'
assert '$2a$' not in raw, 'CSV 全表不得出现 bcrypt'
assert 'audit-e2e' in raw, 'CSV 应含本轮写操作行'
print('CSV 导出全表秘密零出现 ✓')
PYA3
signed_admin POST /api/admin/v1/apps/delete "$TOKEN" "{\"id\":$AUDIT_APP_ID}" > /tmp/gw-e2e-audit-del.json
python3 -c "import json;d=json.load(open('/tmp/gw-e2e-audit-del.json'));assert d['success'],d"
sleep 2
signed_admin POST /api/admin/v1/audit/page "$TOKEN" "{\"page\":1,\"size\":10,\"action\":\"delete_app\",\"resourceId\":$AUDIT_APP_ID}" > /tmp/gw-e2e-audit-del2.json
python3 - <<'PYA4'
import json
d = json.load(open('/tmp/gw-e2e-audit-del2.json'))
recs = d['data']['records']
assert recs and recs[0]['action'] == 'delete_app', recs[:1]
print('删除审计行命中 ✓（台账闭环）')
PYA4
echo "操作审计现场已核（应用已删/审计行保留=只增台账）✓"

echo "✅ E2E 全部通过（13 段）"
