#!/usr/bin/env node
// load-node.mjs — 200 并发 SSE 压测（task 9.3 的零依赖 Node 实现；k6 脚本见同目录 stream-test.js）
// ⚠️ 过期脚本（2026-11-28）：管理面已切动作式 POST + Zone 签名鉴权（本脚本仍是旧 GET/PUT 协议且未签名），重跑压测前须按 scripts/e2e.sh 的 signed_admin 助手重写
// 自动准备：创建/复用压测别名（路由到 mock 渠道）+ 签发压测密钥
//   node scripts/k6/load-node.mjs
import http from 'node:http';

const BASE = process.env.BASE || 'http://localhost:8215';
const CONCURRENCY = 200;
const STREAM_SECONDS = 30;

const stats = { ok: 0, fail: 0, done: 0, aborted: 0, ttft: [], total: [] };
const adminLogin = async () => {
  const r = await fetch(`${BASE}/api/admin/v1/auth/login`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: 'admin123' }),
  });
  return (await r.json()).data.token;
};

const admin = await adminLogin();
const j = async (path, opts = {}) => {
  const r = await fetch(BASE + path, { ...opts, headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${admin}`, ...(opts.headers || {}) } });
  return r.json();
};

// ① 压测别名 → mock 渠道
const routes = await j('/api/admin/v1/routes');
let bench = (routes.data.records || routes.data).find((r) => r.alias === 'test-bench');
const channels = await j('/api/admin/v1/channels');
const mock = (channels.data.records || channels.data).find((c) => c.provider === 'mock');
if (!mock) { console.error('❌ 缺 mock 渠道'); process.exit(1); }
await fetch(`${BASE}/api/admin/v1/channels/${mock.id}`, {
  method: 'PUT', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${admin}` },
  body: JSON.stringify({ extra: JSON.stringify({ chunkIntervalMs: 10, totalTokens: 20, failRate: 0, failCode: 500 }) }),
});
const mockModels = await j(`/api/admin/v1/channels/${mock.id}/models`);
const modelId = (mockModels.data[0] || (mockModels.data.records || [])[0]).id;
if (bench) {
  await j(`/api/admin/v1/routes/${bench.id}/targets`, { method: 'PUT', body: JSON.stringify({ targets: [{ channelId: mock.id, modelId, priority: 100 }] }) });
} else {
  const created = await j('/api/admin/v1/routes', { method: 'POST', body: JSON.stringify({ alias: 'test-bench', maxFailover: 2, status: 1, remark: '压测专用' }) });
  await j(`/api/admin/v1/routes/${created.data.id}/targets`, { method: 'PUT', body: JSON.stringify({ targets: [{ channelId: mock.id, modelId, priority: 100 }] }) });
}
await new Promise((r) => setTimeout(r, 5300)); // 等待热生效

// ② 压测密钥（专用应用，避免限流干扰）
let apps = await j('/api/admin/v1/apps?size=200');
let benchApp = (apps.data.records || apps.data).find((a) => a.appCode === 'bench-app');
if (!benchApp) {
  benchApp = (await j('/api/admin/v1/apps', { method: 'POST', body: JSON.stringify({ appCode: 'bench-app', name: '压测应用', status: 1, qpmLimit: 100000, concurrencyLimit: 500, dailyTokenQuota: 0, monthlyTokenQuota: 0, remark: '压测专用' }) })).data;
}
const issued = await j(`/api/admin/v1/apps/${benchApp.id}/keys`, { method: 'POST', body: JSON.stringify({ name: 'bench' }) });
const KEY = issued.data.plaintext;
console.log(`压测密钥: ${KEY.slice(0, 12)}…  别名: test-bench → ${mock.code}`);

// ③ 流式压测
const one = (id, abortAtMs) => new Promise((resolve) => {
  const t0 = performance.now();
  let ttftRecorded = false;
  let settled = false;
  const settle = (fn) => { if (!settled) { settled = true; fn(); } };
  const req = http.request(`${BASE}/v1/chat/completions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${KEY}` },
  }, (res) => {
    const idleTimer = setTimeout(() => {
      req.destroy();
      if (!settled) { settled = true; stats.fail++; stats._idle=(stats._idle||0)+1; resolve(); }
    }, 15000);
    const clearIdle = () => clearTimeout(idleTimer);
    res.on('end', () => { clearIdle(); });
    if (res.statusCode !== 200) {
      stats['_status_' + res.statusCode] = (stats['_status_' + res.statusCode] || 0) + 1;
      settle(() => { stats.fail++; resolve(); });
      res.resume();
      return;
    }
    let buf = '';
    res.on('data', (chunk) => {
      try {
      buf += chunk;
      if (!ttftRecorded) { ttftRecorded = true; stats.ttft.push(performance.now() - t0); }
      } catch (e) { stats.fail++; if (!stats._dataErr) { stats._dataErr = 1; console.log("[data 异常]", e && e.message, e && e.constructor.name); } }
    });
    res.on('end', () => {
      stats.ok++;
      stats.total.push(performance.now() - t0);
      if (buf.includes('[DONE]')) stats.done++;
      settle(() => resolve());
    });
    res.on('error', () => { clearIdle(); settle(() => { stats.fail++; stats._resErr=(stats._resErr||0)+1; resolve(); }); });
    if (abortAtMs) {
      setTimeout(() => {
        clearIdle();
        if (!settled) { settled = true; stats.aborted++; resolve(); }
        req.destroy();
      }, abortAtMs);
    }
  });
  req.on('error', () => { settle(() => { stats.fail++; stats._reqErr=(stats._reqErr||0)+1; resolve(); }); });
  req.write(JSON.stringify({ model: 'test-bench', messages: [{ role: 'user', content: '压测' }], stream: true, max_tokens: 16 }));
  req.end();
});

// 阶梯：50 → 120 → 200，各 10s；每阶段等待实际完成（流有 15s 超时保护）
const stages = [50, 120, 200];
for (let stage = 0; stage < stages.length; stage++) {
  const target = stages[stage];
  const stageEnd = Date.now() + 10000;
  console.log(`阶段 ${stage + 1}: ${target} 并发（10s）`);
  const batch = [];
  for (let i = 0; i < target; i++) {
    batch.push((async () => {
      while (Date.now() < stageEnd) {
        await one(`s${stage}-${i}`, 0);
      }
    })());
  }
  await Promise.race([Promise.all(batch), new Promise((r) => setTimeout(r, 12000))]);
}
console.log('断连取消专项: 10 并发 × 150ms 提前断开');
{
  const batch = [];
  for (let i = 0; i < 10; i++) {
    batch.push(one(`abort-${i}`, 150));
  }
  await Promise.race([Promise.all(batch), new Promise((r) => setTimeout(r, 3000))]);
}

const pct = (arr, p) => {
  if (!arr.length) return '—';
  const s = [...arr].sort((a, b) => a - b);
  return s[Math.floor(s.length * p)].toFixed(0);
};
console.log('───────────────');
console.log('非200分布: '+Object.entries(stats).filter(([k])=>k.startsWith('_status_')).map(([k,v])=>k+'='+v).join(', ')||'(无)');
console.log('失败构成: idle='+(stats._idle||0)+' resErr='+(stats._resErr||0)+' reqErr='+(stats._reqErr||0));
console.log(`完成流: ${stats.ok}（含 [DONE] ${stats.done}）  失败: ${stats.fail}  断连取消: ${stats.aborted}`);
console.log(`TTFT(首帧到达): p50=${pct(stats.ttft, .5)}ms p95=${pct(stats.ttft, .95)}ms p99=${pct(stats.ttft, .99)}ms`);
console.log(`整流耗时:       p50=${pct(stats.total, .5)}ms p95=${pct(stats.total, .95)}ms p99=${pct(stats.total, .99)}ms`);
console.log('验收口径：丢帧率 =', stats.ok ? ((stats.ok - stats.done) / stats.ok * 100).toFixed(2) + '%' : '—', '（>0 即丢帧）');
console.log('断连取消验证：日志中 client_aborted 计数应随 aborter 增加（管理台/DB 核对）');
