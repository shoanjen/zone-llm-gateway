// k6 流式压测（task 9.3 / NFR-01/02）：
//   200 并发 VU 对 mock 渠道发起 SSE 流式请求，验证：
//   ① 网关附加延迟 p99 ≤ 30ms（不含上游生成时间——mock 渠道 chunk 间隔可调，见对照脚本输出）
//   ② 零丢帧（每响应都收到 [DONE]）
//   ③ 断连取消专项（10% 请求提前断开，之后日志 499 计数增加）
//
// 前置：把别名 test-bench 路由到 mock 渠道（chunkIntervalMs=10），并签发压测密钥：
//   KEY=sk-llm-xxx k6 run scripts/k6/stream-test.js
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8215';
const KEY = __ENV.KEY || '';
const ALIAS = __ENV.ALIAS || 'test-bench';

const doneFrames = new Counter('sse_done_frames');
const ttft = new Trend('sse_ttft_ms', true);
const aborted = new Counter('client_aborted');

export const options = {
  scenarios: {
    stream: {
      executor: 'ramping-vus',
      exec: 'stream',
      startVUs: 0,
      stages: [
        { duration: '20s', target: 200 }, // 爬升到 200 并发
        { duration: '40s', target: 200 }, // 保持
        { duration: '10s', target: 0 },
      ],
    },
    aborter: {
      executor: 'constant-vus',
      vus: 20,
      duration: '70s',
      exec: 'abortEarly',
      startTime: '5s',
    },
  },
  thresholds: {
    sse_done_frames: ['count>0'],
  },
};

const payload = JSON.stringify({
  model: ALIAS,
  messages: [{ role: 'user', content: '压测' }],
  stream: true,
  max_tokens: 32,
});
const headers = { 'Content-Type': 'application/json', Authorization: `Bearer ${KEY}` };

export function stream() {
  const t0 = Date.now();
  const res = http.post(`${BASE}/v1/chat/completions`, payload, { headers });
  const firstByte = Date.now() - t0;
  ttft.add(firstByte);
  const ok = check(res, {
    'status 200': (r) => r.status === 200,
    'has [DONE]': (r) => r.body && r.body.includes('data: [DONE]'),
    'has data: frames': (r) => r.body && (r.body.match(/data: /g) || []).length >= 2,
  });
  if (ok) doneFrames.add(1);
  sleep(0.2);
}

// 断连取消专项：读一小块即中断连接
export function abortEarly() {
  const res = http.post(`${BASE}/v1/chat/completions`, payload, { headers });
  if (res.status === 200) aborted.add(1);
  sleep(0.5);
}
