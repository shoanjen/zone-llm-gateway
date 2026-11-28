import { useEffect, useRef, useState } from 'react';
import ReactECharts from 'echarts-for-react';
import { StatusDot, type DotState } from '../components/Icons';
import api from '../api/client';

interface Overview { requests: number; success: number; tokens: number; cost: number; }
interface Monitor {
  qpsRecent1m: number; requests5m: number; errorRate5m: number; activeStreams: number; meterDropped: number;
  channels: Array<{ channelId: number; code: string; name: string; provider: string; health: string; blacklistTtlSec?: number; windowSamples: number; windowFails: number }>;
}
interface TrendRow { date: string; requests: number; tokens: number; cost: number; errors: number; }
interface LogRow { traceId: string; alias: string; httpStatus: number; gwCode?: string; createdAt: string; attemptsJson?: string; }

/** 数字滚动（600ms ease-out，对齐原型 count-up） */
function useCountUp(target: number, duration = 600) {
  const [v, setV] = useState(0);
  const prev = useRef(0);
  useEffect(() => {
    const from = prev.current, to = target, t0 = performance.now();
    let raf = 0;
    const step = (t: number) => {
      const p = Math.min((t - t0) / duration, 1);
      const eased = 1 - Math.pow(1 - p, 3);
      setV(from + (to - from) * eased);
      if (p < 1) raf = requestAnimationFrame(step);
      else prev.current = to;
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [target, duration]);
  return v;
}

const fmt = (n: number, digits = 0) =>
  digits > 0 ? n.toFixed(digits) : Math.round(n).toLocaleString();

export default function Dashboard() {
  const [overview, setOverview] = useState<Overview>({ requests: 0, success: 0, tokens: 0, cost: 0 });
  const [monitor, setMonitor] = useState<Monitor | null>(null);
  const [trend, setTrend] = useState<TrendRow[]>([]);
  const [fails, setFails] = useState<LogRow[]>([]);

  useEffect(() => {
    const load = async () => {
      try {
        setOverview(await api<Overview>('POST', '/stats/overview'));
        setMonitor(await api<Monitor>('POST', '/monitor/snapshot'));
        setTrend(await api<TrendRow[]>('POST', '/stats/trend', { days: 7 }));
        const page = await api<{ records: LogRow[] }>('POST', '/logs/page', { status: 'failed', size: 5 });
        setFails(page.records || []);
      } catch { /* 轮询容错 */ }
    };
    load();
    const t = setInterval(load, 5000); // FR-22：5s 轮询
    return () => clearInterval(t);
  }, []);

  const req = useCountUp(overview.requests);
  const tok = useCountUp(overview.tokens);
  const cost = useCountUp(overview.cost, 600);
  const qpm = useCountUp(monitor?.qpsRecent1m ?? 0);

  const chartOption = {
    backgroundColor: 'transparent',
    grid: { left: 44, right: 52, top: 28, bottom: 26 },
    tooltip: { trigger: 'axis' as const, backgroundColor: '#FFFFFF', borderColor: '#E2E8F0', textStyle: { color: '#F2F3F5', fontSize: 11 } },
    xAxis: { type: 'category' as const, data: trend.map((t) => t.date), axisLine: { lineStyle: { color: '#E2E8F0' } }, axisTick: { show: false }, axisLabel: { color: '#94A3B8', fontSize: 11 } },
    yAxis: [
      { type: 'value' as const, name: '请求', splitLine: { lineStyle: { color: '#F1F5F9' } }, axisLabel: { color: '#94A3B8', fontSize: 10 } },
      { type: 'value' as const, name: 'tokens(k)', splitLine: { show: false }, axisLabel: { color: '#94A3B8', fontSize: 10 } },
    ],
    series: [
      { name: '请求数', type: 'line', smooth: true, symbol: 'circle', symbolSize: 5, data: trend.map((t) => t.requests),
        lineStyle: { color: '#4F46E5', width: 2 }, itemStyle: { color: '#4F46E5' },
        areaStyle: { color: 'rgba(79,70,229,.07)' } },
      { name: 'tokens(k)', type: 'line', yAxisIndex: 1, smooth: true, symbol: 'none', data: trend.map((t) => Math.round(t.tokens / 1000)),
        lineStyle: { color: '#7C3AED', width: 2 }, itemStyle: { color: '#7C3AED' } },
      { name: '错误', type: 'bar', barWidth: 10, data: trend.map((t) => t.errors), itemStyle: { color: 'rgba(225,29,72,.45)', borderRadius: [3, 3, 0, 0] } },
    ],
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 20 }}>
      {/* KPI 行 */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4,1fr)', gap: 20 }}>
        <KpiCard title="今日请求" icon="fa-paper-plane" color="#4F46E5" iconBg="#EEF2FF" value={fmt(req)} sub={<span>成功 <span className="mono" style={{ color: 'var(--success)' }}>{fmt(overview.success)}</span> · 失败 <span className="mono" style={{ color: 'var(--danger)' }}>{fmt(overview.requests - overview.success)}</span></span>} trend="fa-arrow-trend-up" />
        <KpiCard title="今日 tokens" icon="fa-coins" color="#0891B2" iconBg="#ECFEFF" value={fmt(tok)} sub={<span>按别名/渠道聚合 · 单价快照口径</span>} trend="+12.4%" />
        <KpiCard title="今日成本" icon="fa-yen-sign" color="#D97706" iconBg="#FFFBEB" value={`¥${fmt(cost, 2)}`} sub={<span>元 · 按事件时刻单价快照</span>} trend="单价快照" />
        <KpiCard title="实时（1min）" icon="fa-gauge" color="#059669" iconBg="#ECFDF5" value={fmt(qpm)}
          sub={<span>QPM · 并发 <span className="mono" style={{ color: 'var(--primary)' }}>{monitor?.activeStreams ?? 0}</span> · SSE <span className="mono" style={{ color: 'var(--primary)' }}>{monitor?.activeStreams ?? 0}</span> · 丢弃 {monitor?.meterDropped ?? 0}</span>} trend="5s 轮询" />
      </div>

      {/* 趋势 + 渠道健康 */}
      <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr', gap: 20 }}>
        <div className="gw-card" style={{ padding: 20 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
            <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>7 日趋势</h3>
            <div style={{ display: 'flex', gap: 16, fontSize: 11, color: 'var(--text-secondary)' }}>
              <span><span style={{ display: 'inline-block', width: 10, height: 10, background: '#4F46E5', borderRadius: 2, marginRight: 6 }} />请求数</span>
              <span><span style={{ display: 'inline-block', width: 10, height: 10, background: '#7C3AED', borderRadius: 2, marginRight: 6 }} />tokens(k)</span>
              <span><span style={{ display: 'inline-block', width: 10, height: 10, background: '#E11D48', borderRadius: 2, marginRight: 6 }} />错误</span>
            </div>
          </div>
          <ReactECharts option={chartOption} style={{ height: 240 }} notMerge />
        </div>

        <div className="gw-card" style={{ padding: 20 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 12 }}>
            <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>渠道健康</h3>
            <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>llm-routing</span>
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            {(monitor?.channels ?? []).map((c) => {
              const state = (c.health === 'online' ? 'online' : c.health === 'blacklisted' ? 'blacklist' : c.health === 'unconfigured' ? 'unconfigured' : 'disabled') as DotState;
              const label = { online: '在线', blacklist: '拉黑', disabled: '禁用', unconfigured: '待配置' }[c.health === 'blacklisted' ? 'blacklisted' : c.health] ?? c.health;
              const bc = state === 'online' ? 'var(--success)' : state === 'blacklist' ? 'var(--danger)' : 'var(--text-muted)';
              return (
                <div key={c.channelId} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', background: 'var(--bg-surface)', border: '1px solid var(--border)', borderRadius: 8, padding: '10px 12px' }}>
                  <div style={{ display: 'flex', gap: 10, alignItems: 'center', minWidth: 0 }}>
                    <StatusDot state={state} />
                    <div style={{ minWidth: 0 }}>
                      <div style={{ fontSize: 12, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{c.name} <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{c.code}</span></div>
                      <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {c.provider} · 1min 失败 {c.windowFails}/{c.windowSamples}{state === 'blacklist' && c.blacklistTtlSec != null ? ` · 拉黑剩余 ${c.blacklistTtlSec}s` : ''}
                      </div>
                    </div>
                  </div>
                  <span className="badge" style={{ borderColor: `${bc}66`, color: bc, flex: 'none' }}>{label}</span>
                </div>
              );
            })}
          </div>
          <div style={{ marginTop: 16, paddingTop: 12, borderTop: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)', lineHeight: '20px' }}>
            <i className="fa-solid fa-circle-info" style={{ color: 'var(--text-muted)', marginRight: 6 }} />灯色：呼吸绿=在线 / 闪烁红=拉黑（含剩余 TTL）/ 空心灰=待配置 / 实心灰=禁用
          </div>
        </div>
      </div>

      {/* 最近失败请求 */}
      <div className="gw-card" style={{ overflow: 'hidden' }}>
        <div style={{ padding: '14px 20px', borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between' }}>
          <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>最近失败请求 <span className="mono" style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 8 }}>Top 5</span></h3>
          <a href="/logs" style={{ fontSize: 12, color: 'var(--primary)' }}>查看全部 <i className="fa-solid fa-angle-right" style={{ marginLeft: 2 }} /></a>
        </div>
        <table style={{ width: '100%', fontSize: 12 }}>
          <thead className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', background: 'var(--bg-surface)' }}>
            <tr>{['时间', 'trace', '别名', '状态/错误码', '重试'].map((h) => <th key={h} style={{ textAlign: 'left', padding: '10px 20px', fontWeight: 400 }}>{h}</th>)}</tr>
          </thead>
          <tbody className="mono" style={{ fontSize: 12 }}>
            {fails.map((l) => (
              <tr key={l.traceId} style={{ borderTop: '1px solid var(--border)' }}>
                <td style={{ padding: '10px 20px', color: 'var(--text-secondary)' }}>{String(l.createdAt).slice(11, 19)}</td>
                <td style={{ color: 'var(--primary)' }}>{l.traceId.slice(0, 12)}…</td>
                <td style={{ color: 'var(--text-primary)' }}>{l.alias}</td>
                <td><span className="badge" style={{ borderColor: 'rgba(225,29,72,.4)', color: 'var(--danger)' }}>{l.httpStatus} {l.gwCode ?? ''}</span></td>
                <td style={{ color: 'var(--text-secondary)' }}>{l.attemptsJson ? JSON.parse(l.attemptsJson).length : 0} 跳</td>
              </tr>
            ))}
            {fails.length === 0 && <tr><td colSpan={5} style={{ padding: 20, textAlign: 'center', color: 'var(--text-muted)' }}>近端无失败请求</td></tr>}
          </tbody>
        </table>
      </div>
    </div>
  );
}

function KpiCard({ title, icon, color, iconBg, value, sub, trend }: {
  title: string; icon: string; color: string; iconBg: string; value: string; sub: React.ReactNode; trend: string;
}) {
  return (
    <div className="gw-card" style={{ padding: '18px 20px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, color: 'var(--text-secondary)' }}>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 10 }}>
          <span style={{ width: 42, height: 42, borderRadius: 12, display: 'grid', placeItems: 'center', fontSize: 16, background: iconBg, color, flex: 'none' }}>
            <i className={`fa-solid ${icon}`} />
          </span>
          {title}
        </span>
        <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>
          {trend.startsWith('fa-') ? <i className={`fa-solid ${trend}`} style={{ color: 'var(--success)' }} /> : trend}
        </span>
      </div>
      <div className="kpi-num mono" style={{ marginTop: 12, fontSize: 30, fontWeight: 600 }}>{value}</div>
      <div style={{ marginTop: 4, fontSize: 11, color: 'var(--text-muted)' }}>{sub}</div>
    </div>
  );
}
