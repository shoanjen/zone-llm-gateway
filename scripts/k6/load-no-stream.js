// k6 非流式并发压测（辅助）：纯附加延迟测量更直观（mock complete 无生成时间）
//   KEY=sk-llm-xxx ALIAS=test-bench k6 run scripts/k6/load-no-stream.js
import http from 'k6/http';
import { check, sleep, trend } from 'k6';

const BASE = __ENV.BASE || 'http://localhost:8215';
const KEY = __ENV.KEY || '';
const ALIAS = __ENV.ALIAS || 'test-bench';

export const options = {
  scenarios: {
    rps: { executor: 'ramping-arrival-rate', startRate: 10, timeUnit: '1s',
      stages: [{ duration: '15s', target: 200 }, { duration: '45s', target: 200 }, { duration: '10s', target: 0 }],
      preAllocatedVUs: 300, maxVUs: 400 },
  },
  thresholds: {
    'http_req_duration': ['p(99)<800'], // 非流式整响应（含 mock 延迟 5ms + chunk 逻辑）
  },
};

const headers = { 'Content-Type': 'application/json', Authorization: `Bearer ${KEY}` };
const payload = JSON.stringify({
  model: ALIAS,
  messages: [{ role: 'user', content: 'ping' }],
  stream: false,
  max_tokens: 8,
});

export default function () {
  const res = http.post(`${BASE}/v1/chat/completions`, payload, { headers });
  check(res, { 'status 200': (r) => r.status === 200 });
  sleep(0.05);
}
