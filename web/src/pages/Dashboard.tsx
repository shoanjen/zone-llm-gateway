import { useEffect, useRef, useState } from 'react';
import ReactECharts from 'echarts-for-react';
import { StatusDot, type DotState } from '../components/Icons';
import api from '../api/client';
import { getLogPlatformUrl } from '../api/runtimeConfig';

interface Overview { requests: number; success: number; tokens: number; cost: number; }
interface Monitor {
  qpsRecent1m: number; requests5m: number; errorRate5m: number; activeStreams: number; activeConcurrency: number; meterDropped: number; droppedAudits?: number;
  channels: Array<{ channelId: number; code: string; name: string; provider: string; health: string; blacklistTtlSec?: number; windowSamples: number; windowFails: number }>;
}
interface TrendRow { date: string; requests: number; tokens: number; cost: number; errors: number; }
interface BudgetSummary { watchCount: number; overCount: number; items: unknown[]; }

/**
 * 「今日 tokens」的环比角标：取趋势接口最后两行（昨日、今日）计算。
 * 不足两行或昨日 tokens 不大于 0 时没有可比基准，返回 null（不显示角标）。
 */
export function tokenTrendBadge(trend: TrendRow[]): string | null {
  if (trend.length < 2) {
    return null;
  }
  const yesterday = trend[trend.length - 2].tokens;
  const today = trend[trend.length - 1].tokens;
  if (!(yesterday > 0)) {
    return null;
  }
  const magnitude = (Math.abs((today - yesterday) / yesterday) * 100).toFixed(1);
  if (magnitude === '0.0') {
    return '0.0%'; // 四舍五入后为 0 的微小变化不出现 -0.0%
  }
  return `${today >= yesterday ? '+' : '-'}${magnitude}%`;
}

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
  // 日志平台地址：运行时下发（未配置为 null → 不显示失败请求检索卡片）
  const logPlatformUrl = getLogPlatformUrl();
  const [overview, setOverview] = useState<Overview>({ requests: 0, success: 0, tokens: 0, cost: 0 });
  const [monitor, setMonitor] = useState<Monitor | null>(null);
  const [trend, setTrend] = useState<TrendRow[]>([]);
  const [budget, setBudget] = useState<BudgetSummary | null>(null);

  useEffect(() => {
    const load = async () => {
      try {
        setOverview(await api<Overview>('POST', '/stats/overview'));
        setMonitor(await api<Monitor>('POST', '/monitor/snapshot'));
        setTrend(await api<TrendRow[]>('POST', '/stats/trend', { days: 7 }));
        setBudget(await api<BudgetSummary>('POST', '/budgets/status'));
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
        <KpiCard title="今日 tokens" icon="fa-coins" color="#0891B2" iconBg="#ECFEFF" value={fmt(tok)} sub={<span>按别名/渠道聚合 · 单价快照口径</span>} trend={tokenTrendBadge(trend)} />
        <KpiCard title="今日成本" icon="fa-yen-sign" color="#D97706" iconBg="#FFFBEB" value={`¥${fmt(cost, 2)}`} sub={<span>元 · 按事件时刻单价快照</span>} trend="单价快照" />
        <KpiCard title="实时（1min）" icon="fa-gauge" color="#059669" iconBg="#ECFDF5" value={fmt(qpm)}
          sub={<span>QPM · 并发 <span className="mono" style={{ color: 'var(--primary)' }}>{monitor?.activeConcurrency ?? 0}</span> · SSE <span className="mono" style={{ color: 'var(--primary)' }}>{monitor?.activeStreams ?? 0}</span> · 丢弃 {monitor?.meterDropped ?? 0}</span>} trend="5s 轮询" />
      </div>

      {(budget?.watchCount ?? 0) + (budget?.overCount ?? 0) > 0 && (
        <div style={{ padding: '10px 16px', borderRadius: 12, fontSize: 13, display: 'flex', gap: 16, alignItems: 'center',
          background: budget && budget.overCount > 0 ? 'rgba(225,29,72,.06)' : 'rgba(217,119,6,.07)',
          border: `1px solid ${budget && budget.overCount > 0 ? 'rgba(225,29,72,.3)' : 'rgba(217,119,6,.3)'}`,
          color: budget && budget.overCount > 0 ? 'var(--rose)' : 'var(--amber)' }}>
          <i className="fa-solid fa-scale-balanced" />
          <span>本月预算：触阈 <span className="mono">{budget?.watchCount ?? 0}</span> · 超支 <span className="mono">{budget?.overCount ?? 0}</span></span>
          <a href="/stats" style={{ marginLeft: 'auto', fontSize: 12 }}>前往预算管控 →</a>
        </div>
      )}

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

      {/* 失败请求检索（明细检索跳平台 Grafana 预过滤失败视图；未配置平台地址时不显示，批 1 解耦） */}
      {logPlatformUrl && (
      <div className="gw-card" style={{ padding: '18px 20px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
        <div style={{ lineHeight: 1.5 }}>
          <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>失败请求检索</h3>
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 4 }}>
            调用明细已迁至 zone-log-platform（access 流，保留 90 天）；trace 排障经 Grafana 全链路关联视图
          </div>
        </div>
        <a
          href={`${logPlatformUrl}/d/zlog-search?viewPanel=14&from=now-24h&to=now`}
          target="_blank"
          rel="noreferrer"
          className="btn btn-primary"
          style={{ flexShrink: 0, textDecoration: 'none', display: 'inline-flex', alignItems: 'center', gap: 6 }}
        >
          <i className="fa-solid fa-arrow-up-right-from-square" style={{ fontSize: 11 }} />
          在 Grafana 中查看失败请求
        </a>
      </div>
      )}
    </div>
  );
}

function KpiCard({ title, icon, color, iconBg, value, sub, trend }: {
  title: string; icon: string; color: string; iconBg: string; value: string; sub: React.ReactNode;
  /** 右上角标：图标类名、说明文案或环比角标；null 时不渲染 */
  trend: string | null;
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
        {trend != null && (
          <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>
            {trend.startsWith('fa-') ? <i className={`fa-solid ${trend}`} style={{ color: 'var(--success)' }} /> : trend}
          </span>
        )}
      </div>
      <div className="kpi-num mono" style={{ marginTop: 12, fontSize: 30, fontWeight: 600 }}>{value}</div>
      <div style={{ marginTop: 4, fontSize: 11, color: 'var(--text-muted)' }}>{sub}</div>
    </div>
  );
}
