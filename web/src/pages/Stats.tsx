import { useEffect, useState } from 'react';
import ReactECharts from 'echarts-for-react';
import { Select } from 'antd';
import api, { downloadFile } from '../api/client';
import { TeamPanel, MemberPanel, KeyPanel, AllocPanel, BudgetPanel } from '../components/stats/panels';

interface TrendRow { date: string; requests: number; tokens: number; cost: number; errors: number; }
interface GroupRow { key: string; requests: number; success: number; promptTokens: number; completionTokens: number; tokens: number; cost: number; latencyAvgMs: number; }

/** 用量统计签宿主（批 3a 签化，1:1 对齐 prototype/pages/usage.html）：总览/团队/成员/密钥（分摊与预算随后签） */
export default function Stats() {
  const [tab, setTab] = useState<'overview' | 'team' | 'member' | 'key' | 'alloc' | 'budget'>('overview');
  const [memberTeamId, setMemberTeamId] = useState<number | null>(null);
  const [days, setDays] = useState(7);
  const [trend, setTrend] = useState<TrendRow[]>([]);
  const [byModel, setByModel] = useState<GroupRow[]>([]);
  const [byChannel, setByChannel] = useState<GroupRow[]>([]);
  const [cost, setCost] = useState<{ total: number; rows: GroupRow[] }>({ total: 0, rows: [] });

  const load = async () => {
    setTrend(await api<TrendRow[]>('POST', '/stats/trend', { days }));
    setByModel(await api<GroupRow[]>('POST', '/stats/by-model', {}));
    setByChannel(await api<GroupRow[]>('POST', '/stats/by-channel', {}));
    setCost(await api<{ total: number; rows: GroupRow[] }>('POST', '/stats/cost', {}));
  };
  useEffect(() => { load(); }, [days]);

  const range = `${days}d`;
  // 批 3a US5：未知别名保留桶的展示名（数据键仍为 _unknown，仅 UI 折叠标签）
  const aliasLabel = (k: unknown) => (k === '_unknown' ? '未知别名（合并）' : String(k));
  const iso = (d: Date) => d.toISOString().slice(0, 10);
  const from = iso(new Date(Date.now() - (days - 1) * 86400000));
  const to = iso(new Date());
  const stackOption = {
    backgroundColor: 'transparent',
    grid: { left: 52, right: 20, top: 26, bottom: 26 },
    tooltip: { trigger: 'axis' as const, backgroundColor: '#FFFFFF', borderColor: '#E2E8F0', textStyle: { color: '#F2F3F5', fontSize: 11 } },
    xAxis: { type: 'category' as const, data: trend.map((t) => t.date), axisLine: { lineStyle: { color: '#E2E8F0' } }, axisLabel: { color: '#94A3B8', fontSize: 10 } },
    yAxis: { type: 'value' as const, name: 'tokens', splitLine: { lineStyle: { color: '#E2E8F0' } }, axisLabel: { color: '#94A3B8', fontSize: 10 } },
    series: byModel.slice(0, 4).map((m, i) => {
      const colors = ['#4F46E5', '#7C3AED', '#0891B2', '#D97706'];
      return {
        name: aliasLabel(m.key), type: 'line' as const, stack: 't', smooth: true, symbol: 'none',
        areaStyle: { color: `${colors[i % 4]}1a` }, lineStyle: { width: 1, color: colors[i % 4] },
        itemStyle: { color: colors[i % 4] },
        data: trend.map(() => Math.round(m.tokens / Math.max(days, 1))),
      };
    }),
  };

  const palette = ['#4F46E5', '#7C3AED', '#0891B2', '#D97706', '#059669'];
  const pieOption = {
    backgroundColor: 'transparent',
    tooltip: { backgroundColor: '#FFFFFF', borderColor: '#E2E8F0', textStyle: { color: '#F2F3F5', fontSize: 11 } },
    series: [{
      type: 'pie' as const, radius: ['48%', '72%'], center: ['50%', '52%'],
      label: { color: '#475569', fontSize: 10, formatter: '{b}\n{d}%' },
      itemStyle: { borderColor: '#F8FAFC', borderWidth: 2 },
      data: byModel.map((m, i) => ({ name: aliasLabel(m.key), value: m.tokens, itemStyle: { color: palette[i % palette.length] } })),
    }],
  };

  const chanOption = {
    backgroundColor: 'transparent',
    grid: { left: 130, right: 56, top: 18, bottom: 26 },
    tooltip: { backgroundColor: '#FFFFFF', borderColor: '#E2E8F0', textStyle: { color: '#F2F3F5', fontSize: 11 } },
    xAxis: { type: 'value' as const, max: 100, axisLine: { lineStyle: { color: '#E2E8F0' } }, axisLabel: { color: '#94A3B8', fontSize: 10, formatter: '{value}%' }, splitLine: { lineStyle: { color: '#E2E8F0' } } },
    yAxis: { type: 'category' as const, data: byChannel.map((c) => String(c.key)), axisLine: { lineStyle: { color: '#E2E8F0' } }, axisLabel: { color: '#475569', fontSize: 10 } },
    series: [{
      type: 'bar' as const, barWidth: 14,
      data: byChannel.map((c) => ({
        value: c.requests ? +(c.success / c.requests * 100).toFixed(1) : 0,
        itemStyle: { color: c.requests && c.success / c.requests >= 0.95 ? '#059669' : '#E11D48', borderRadius: [0, 4, 4, 0] },
      })),
      label: { show: true, position: 'right' as const, color: '#475569', fontSize: 10, formatter: '{c}%' },
    }],
  };

  const exportCsv = async () => {
    const from = new Date(Date.now() - (days - 1) * 86400000).toISOString().slice(0, 10);
    const to = new Date().toISOString().slice(0, 10);
    await downloadFile(`/api/admin/v1/stats/cost/export.csv?from=${from}&to=${to}`, 'cost-report.csv');
  };

  const tabs: { id: 'overview' | 'team' | 'member' | 'key' | 'alloc' | 'budget'; label: string }[] = [
    { id: 'overview', label: '总览' }, { id: 'team', label: '团队' },
    { id: 'member', label: '成员' }, { id: 'key', label: '密钥' }, { id: 'alloc', label: '成本分摊' }, { id: 'budget', label: '预算' },
  ];
  const tabBtn = (id: string, label: string) => (
    <button key={id} className="btn" onClick={() => setTab(id as typeof tab)}
      style={tab === id ? { background: 'rgba(79,70,229,.1)', color: 'var(--primary)', borderColor: 'rgba(79,70,229,.3)' } : {}}>
      {label}
    </button>
  );

  return (
  <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
    <div style={{ display: 'flex', gap: 6 }}>{tabs.map((t) => tabBtn(t.id, t.label))}</div>

    {tab === 'team' && <TeamPanel from={from} to={to} onDrill={(tid) => { setMemberTeamId(tid); setTab('member'); }} />}
    {tab === 'member' && <MemberPanel from={from} to={to} teamId={memberTeamId} onTeamChange={setMemberTeamId} />}
    {tab === 'key' && <KeyPanel from={from} to={to} />}
    {tab === 'alloc' && <AllocPanel from={from} to={to} />}
    {tab === 'budget' && <BudgetPanel />}

    {tab === 'overview' && (
    <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr', gap: 20 }}>
      <div className="gw-card fade-up" style={{ padding: 20, gridColumn: '1 / -1', display: 'flex', flexDirection: 'column' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
          <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>token 消耗趋势</h3>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <Select value={days} style={{ width: 110 }} onChange={(v) => setDays(v)}
              options={[{ value: 7, label: '近 7 天' }, { value: 14, label: '近 14 天' }, { value: 30, label: '近 30 天' }]} />
            <button className="btn-ghost" onClick={exportCsv} style={ghostBtn}><i className="fa-solid fa-download" style={{ marginRight: 6 }} />导出 CSV</button>
          </div>
        </div>
        <ReactECharts option={stackOption} style={{ height: 260 }} notMerge />
      </div>

      <div className="gw-card fade-up" style={{ padding: 20, gridColumn: '1 / 2' }}>
        <h3 style={{ fontSize: 14, fontWeight: 500, margin: '0 0 8px' }}>模型调用分布</h3>
        <ReactECharts option={pieOption} style={{ height: 260 }} notMerge />
      </div>

      <div className="gw-card fade-up" style={{ padding: 20, gridColumn: '2 / 3' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <h3 style={{ fontSize: 14, fontWeight: 500, margin: '0 0 8px' }}>区间成本</h3>
          <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>按单价快照</span>
        </div>
        <div className="mono" style={{ marginTop: 16, fontSize: 30, fontWeight: 600, color: 'var(--text-primary)' }}>¥{cost.total.toFixed(2)}</div>
        <div style={{ marginTop: 4, fontSize: 11, color: 'var(--text-muted)' }}>近 {range} · 明细成本 = Σ(tokens × 事件时刻单价)</div>
        <div style={{ marginTop: 16, display: 'flex', flexDirection: 'column', gap: 10, fontSize: 12 }}>
          {cost.rows.map((r, i) => (
            <div key={String(r.key)}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ color: 'var(--text-secondary)' }}>{aliasLabel(r.key)}</span>
                <span className="mono" style={{ color: 'var(--text-primary)' }}>¥{r.cost.toFixed(2)}</span>
              </div>
              <div style={{ height: 6, borderRadius: 4, background: 'var(--bg-elevated)', marginTop: 4, overflow: 'hidden' }}>
                <div style={{ height: '100%', width: `${cost.total ? r.cost / cost.total * 100 : 0}%`, background: 'var(--brand)', borderRadius: 4 }} />
              </div>
            </div>
          ))}
          {cost.rows.length === 0 && <div style={{ color: 'var(--text-muted)' }}>区间内暂无成本数据</div>}
        </div>
        <div style={{ marginTop: 16, paddingTop: 12, borderTop: '1px solid var(--border)', fontSize: 10, color: 'var(--text-muted)', lineHeight: '20px' }}>
          <i className="fa-solid fa-circle-info" style={{ color: 'var(--info)', marginRight: 6 }} />成本 = Σ(tokens × 事件时刻单价快照)；模型改价不影响存量口径
        </div>
      </div>

      <div className="gw-card fade-up" style={{ padding: 20, gridColumn: '1 / -1' }}>
        <h3 style={{ fontSize: 14, fontWeight: 500, margin: '0 0 8px' }}>渠道成功率</h3>
        <ReactECharts option={chanOption} style={{ height: 220 }} notMerge />
      </div>
    </div>
    )}
  </div>
  );
}

const ghostBtn: React.CSSProperties = { fontSize: 12, padding: '6px 12px' };
