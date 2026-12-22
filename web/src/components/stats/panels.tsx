import { useEffect, useState } from 'react';
import { Select } from 'antd';
import api, { downloadFile } from '../../api/client';
import Pager from '../Pager';
import EmptyState from '../EmptyState';

/**
 * 批 3a US1 治理报表面板族（1:1 对齐 prototype/pages/usage.html 团队/成员/密钥签）。
 * 数据=日账归因维度（key_id/owner_member_id 快照）；行点击下钻：团队→成员（团队过滤）。
 */

export interface GroupRow { key: string; requests: number; success: number; promptTokens: number; completionTokens: number; tokens: number; cost: number; latencyAvgMs: number; }
export interface MemberRow { memberId: number; name: string; requestCount: number; successCount: number; totalTokens: number; cost: number; ratio: number; }
export interface KeyRow {
  keyId: number; keyName: string; maskedPrefix: string | null;
  memberId: number | null; memberName: string | null; appId: number | null; appName: string | null;
  requestCount: number; successCount: number; totalTokens: number; cost: number;
  qpmLimit: number | null; concurrencyLimit: number | null; dailyTokenQuota: number | null;
  todayTokens: number; status: number | null;
}

export const TH = { textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' } as const;
export const TD = { padding: '11px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' } as const;

const fmt = (n: number) => n.toLocaleString();
const money = (n: number) => `¥${(+n).toFixed(2)}`;
const pct = (part: number, total: number) => (total > 0 ? `${(part / total * 100).toFixed(1)}%` : '—');
const succColor = (r: number, s: number) => (r > 0 && s / r >= 0.95 ? 'var(--success)' : 'var(--amber)');
const compact = (n: number | null) => (n === null || n === undefined ? '—'
  : n >= 1_000_000 ? `${+(n / 1_000_000).toFixed(1)}M` : n >= 1000 ? `${Math.round(n / 1000)}k` : `${n}`);

/** 团队维度：行点击下钻到该团队的成员视图（name→id 经团队册映射） */
export function TeamPanel({ from, to, onDrill }: { from?: string; to?: string; onDrill: (teamId: number | null) => void }) {
  const [rows, setRows] = useState<GroupRow[]>([]);
  const [nameIds, setNameIds] = useState<Record<string, number>>({});
  useEffect(() => {
    (async () => {
      const [rs, tp] = await Promise.all([
        api<GroupRow[]>('POST', '/stats/by-team', { from, to }),
        api<{ records: { id: number; name: string }[] }>('POST', '/teams/page', { page: 1, size: 200 }),
      ]);
      setRows(rs);
      setNameIds(Object.fromEntries((tp.records ?? []).map((t) => [t.name, t.id])));
    })();
  }, [from, to]);
  const total = rows.reduce((s, r) => s + (r.cost || 0), 0);
  return (
    <div className="gw-card" style={{ overflowX: 'auto' }}>
      {rows.length === 0 ? <EmptyState title="区间内暂无团队用量" hint="调用发生并在日账聚合后展示" /> : (
        <table style={{ minWidth: 860 }}>
          <thead><tr>
            {['团队', '调用', '成功率', 'tokens', '成本', '占比', ''].map((h, i) => <th key={i} style={TH}>{h}</th>)}
          </tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.key} onClick={() => onDrill(nameIds[r.key] ?? null)} style={{ cursor: 'pointer' }}
                title="下钻：该团队的成员用量">
                <td style={{ ...TD, fontWeight: 500 }}>{r.key}</td>
                <td className="mono" style={TD}>{fmt(r.requests)}</td>
                <td className="mono" style={{ ...TD, color: succColor(r.requests, r.success) }}>{pct(r.success, r.requests)}</td>
                <td className="mono" style={TD}>{fmt(r.tokens)}</td>
                <td className="mono" style={TD}>{money(r.cost)}</td>
                <td style={{ ...TD, minWidth: 140 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <div style={{ height: 5, width: 64, borderRadius: 4, background: 'var(--bg-surface)', overflow: 'hidden' }}>
                      <div style={{ height: '100%', width: `${total > 0 ? Math.min(100, r.cost / total * 100) : 0}%`, background: 'var(--primary)' }} />
                    </div>
                    <span className="mono" style={{ fontSize: 11, color: 'var(--text-secondary)' }}>{pct(r.cost, total)}</span>
                  </div>
                </td>
                <td style={{ ...TD, color: 'var(--text-muted)', fontSize: 11 }}><i className="fa-solid fa-arrow-down-long" /></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}

/** 成员维度（归属快照聚合；未归因不出行） */
export function MemberPanel({ from, to, teamId, onTeamChange }: {
  from?: string; to?: string; teamId: number | null; onTeamChange: (id: number | null) => void;
}) {
  const [rows, setRows] = useState<MemberRow[]>([]);
  const [teams, setTeams] = useState<{ value: number; label: string }[]>([]);
  useEffect(() => { api<{ records: { id: number; name: string }[] }>('POST', '/teams/page', { page: 1, size: 200 })
    .then((tp) => setTeams((tp.records ?? []).map((t) => ({ value: t.id, label: t.name })))); }, []);
  useEffect(() => {
    (async () => { setRows(await api<MemberRow[]>('POST', '/stats/by-member', { from, to, teamId: teamId ?? undefined })); })();
  }, [from, to, teamId]);
  return (
    <div className="gw-card" style={{ overflowX: 'auto' }}>
      <div style={{ padding: '12px 16px', borderBottom: '1px solid var(--border)', display: 'flex', gap: 10, alignItems: 'center' }}>
        <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>团队</span>
        <Select allowClear placeholder="全部可见团队" style={{ width: 180 }} value={teamId ?? undefined}
          onChange={(v) => onTeamChange(v ?? null)} options={teams} size="small" />
        <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>按事件时刻归属成员快照聚合（移交/停用不改历史）</span>
      </div>
      {rows.length === 0 ? <EmptyState title="区间内暂无成员用量" /> : (
        <table style={{ minWidth: 820 }}>
          <thead><tr>
            {['成员', '调用', '成功率', 'tokens', '成本', '占比'].map((h) => <th key={h} style={TH}>{h}</th>)}
          </tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.memberId}>
                <td style={{ ...TD, fontWeight: 500 }}>{r.name}</td>
                <td className="mono" style={TD}>{fmt(r.requestCount)}</td>
                <td className="mono" style={{ ...TD, color: succColor(r.requestCount, r.successCount) }}>{pct(r.successCount, r.requestCount)}</td>
                <td className="mono" style={TD}>{fmt(r.totalTokens)}</td>
                <td className="mono" style={TD}>{money(r.cost)}</td>
                <td className="mono" style={{ ...TD, color: 'var(--text-secondary)' }}>{(r.ratio * 100).toFixed(1)}%</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}

/** 密钥维度明细（分页 + 限额状态 + 已删除密钥回退） */
export function KeyPanel({ from, to }: { from?: string; to?: string }) {
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [rows, setRows] = useState<KeyRow[]>([]);
  const [total, setTotal] = useState(0);
  useEffect(() => {
    (async () => {
      const out = await api<{ records: KeyRow[]; total: number }>('POST', '/stats/by-key', { from, to, page, size });
      setRows(out.records); setTotal(out.total);
    })();
  }, [from, to, page, size]);
  return (
    <div className="gw-card">
      <div style={{ overflowX: 'auto' }}>
        {rows.length === 0 ? <EmptyState title="区间内暂无密钥用量" hint="密钥明细仅平台管理员/团队管理员可见管辖范围" /> : (
          <table style={{ minWidth: 1006 }}>
            <thead><tr>
              {['密钥', '掩码', '归属成员', '项目', '调用', '成功率', 'tokens', '成本', '限额 QPM/并发/日tok', '今日 tokens'].map((h) => <th key={h} style={{ ...TH, padding: '9px 9px' }}>{h}</th>)}
            </tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.keyId}>
                  <td style={{ ...TD, padding: '9px 9px', fontWeight: 500 }}>
                    <span className="dot" style={{ display: 'inline-block', width: 7, height: 7, borderRadius: 7, marginRight: 7, background: r.status === null ? 'var(--text-muted)' : r.status ? 'var(--success)' : 'var(--text-muted)' }} />
                    {r.keyName}
                  </td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px', fontSize: 11 }}>{r.maskedPrefix ?? '—'}</td>
                  <td style={{ ...TD, padding: '9px 9px' }}>{r.memberName ?? '—（快照缺失）'}</td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px', fontSize: 11 }}>{r.appName ?? '—'}</td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px' }}>{fmt(r.requestCount)}</td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px', color: succColor(r.requestCount, r.successCount) }}>{pct(r.successCount, r.requestCount)}</td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px' }}>{fmt(r.totalTokens)}</td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px' }}>{money(r.cost)}</td>
                  <td style={{ ...TD, padding: '9px 9px' }}>
                    {r.qpmLimit || r.concurrencyLimit || r.dailyTokenQuota ? (
                      <>
                        <span className="badge mono" style={{ borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)' }}>
                          {r.qpmLimit ?? '—'}/{r.concurrencyLimit ?? '—'}/{compact(r.dailyTokenQuota)}
                        </span>
                        {r.dailyTokenQuota && r.todayTokens / r.dailyTokenQuota >= 0.9 && (
                          <span className="badge" title={`今日 ${fmt(r.todayTokens)}（${pct(r.todayTokens, r.dailyTokenQuota)}）`}
                            style={{ marginLeft: 4, borderColor: 'rgba(217,119,6,.4)', color: 'var(--amber)' }}>日 {(r.todayTokens / r.dailyTokenQuota * 100).toFixed(1)}%</span>
                        )}
                      </>
                    ) : <span style={{ color: 'var(--text-muted)', fontSize: 11 }}>不设限（仅项目级约束）</span>}
                  </td>
                  <td className="mono" style={{ ...TD, padding: '9px 9px' }}>{fmt(r.todayTokens)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {total > 0 && <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />}
    </div>
  );
}

export interface AllocRow { targetId: number | null; targetName: string; parentName: string | null; requestCount: number; successCount: number; totalTokens: number; cost: number; ratio: number; }
export interface AllocView { rows: AllocRow[]; unattributed: AllocRow | null; total: AllocRow; }

const GROUPS: { id: 'TEAM' | 'APP' | 'MEMBER'; label: string }[] = [
  { id: 'TEAM', label: '按团队' }, { id: 'APP', label: '按项目' }, { id: 'MEMBER', label: '按成员' },
];

/** 成本分摊（批 3a US2）：维度分段 + 未归因桶（团队管理员视图为 null 仅并合计）+ 合计行 + 同口径导出 */
export function AllocPanel({ from, to }: { from?: string; to?: string }) {
  const [groupBy, setGroupBy] = useState<'TEAM' | 'APP' | 'MEMBER'>('TEAM');
  const [view, setView] = useState<AllocView | null>(null);
  useEffect(() => {
    (async () => { setView(await api<AllocView>('POST', '/stats/allocation', { from, to, groupBy })); })();
  }, [from, to, groupBy]);
  if (!view) return <div className="gw-card"><EmptyState title="分摊口径加载中" /></div>;
  const moneyCell = (r: AllocRow, strong = false) => (
    <td className="mono" style={{ ...TD, fontWeight: strong ? 600 : 400 }}>{money(r.cost)}</td>
  );
  return (
    <div className="gw-card">
      <div style={{ padding: '12px 16px', borderBottom: '1px solid var(--border)', display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
        {GROUPS.map((g) => (
          <button key={g.id} className="btn" style={{ padding: '5px 14px', fontSize: 12, ...(groupBy === g.id ? { background: 'rgba(79,70,229,.12)', color: 'var(--primary)', borderColor: 'rgba(79,70,229,.4)' } : {}) }}
            onClick={() => setGroupBy(g.id)}>{g.label}</button>
        ))}
        <span style={{ fontSize: 11, color: 'var(--text-muted)', marginLeft: 6 }}>行合计 = 平台总账（±四舍五入），与导出 CSV 同口径</span>
        <button className="btn-ghost" style={{ marginLeft: 'auto', fontSize: 12, padding: '6px 12px' }}
          onClick={() => downloadFile(`/api/admin/v1/stats/allocation/export.csv?from=${from ?? ''}&to=${to ?? ''}&groupBy=${groupBy}`, 'allocation.csv')}>
          <i className="fa-solid fa-download" style={{ marginRight: 6 }} />导出 CSV
        </button>
      </div>
      <div style={{ overflowX: 'auto' }}>
        <table style={{ minWidth: 860 }}>
          <thead><tr>
            {GROUPS[0] && [gLabel(groupBy), '上级', '调用', '成功', 'tokens', '成本', '占比'].map((h) => <th key={h} style={TH}>{h}</th>)}
          </tr></thead>
          <tbody>
            {view.rows.map((r) => (
              <tr key={`${r.targetId}-${r.targetName}`}>
                <td style={{ ...TD, fontWeight: 500 }}>{r.targetName}</td>
                <td style={{ ...TD, color: 'var(--text-muted)' }}>{r.parentName ?? '—'}</td>
                <td className="mono" style={TD}>{fmt(r.requestCount)}</td>
                <td className="mono" style={{ ...TD, color: succColor(r.requestCount, r.successCount) }}>{fmt(r.successCount)}</td>
                <td className="mono" style={TD}>{fmt(r.totalTokens)}</td>
                {moneyCell(r)}
                <td className="mono" style={{ ...TD, color: 'var(--text-secondary)' }}>{(r.ratio * 100).toFixed(1)}%</td>
              </tr>
            ))}
            {view.unattributed && (
              <tr>
                <td style={{ ...TD, color: 'var(--text-muted)' }} title="升级前历史/无法追溯归属密钥的行">
                  <i className="fa-solid fa-circle-question" style={{ marginRight: 6 }} />{view.unattributed.targetName}
                </td>
                <td style={{ ...TD, color: 'var(--text-muted)' }}><span className="badge" style={{ fontSize: 10 }}>key/owner 快照缺失</span></td>
                <td className="mono" style={TD}>{fmt(view.unattributed.requestCount)}</td>
                <td className="mono" style={TD}>{fmt(view.unattributed.successCount)}</td>
                <td className="mono" style={TD}>{fmt(view.unattributed.totalTokens)}</td>
                {moneyCell(view.unattributed)}
                <td className="mono" style={{ ...TD, color: 'var(--text-secondary)' }}>{(view.unattributed.ratio * 100).toFixed(1)}%</td>
              </tr>
            )}
            <tr>
              <td style={{ ...TD, fontWeight: 600, borderTop: '2px solid var(--border-strong)' }}>{view.total.targetName}</td>
              <td style={{ ...TD, borderTop: '2px solid var(--border-strong)' }} />
              <td className="mono" style={{ ...TD, fontWeight: 600, borderTop: '2px solid var(--border-strong)' }}>{fmt(view.total.requestCount)}</td>
              <td className="mono" style={{ ...TD, borderTop: '2px solid var(--border-strong)' }}>{fmt(view.total.successCount)}</td>
              <td className="mono" style={{ ...TD, borderTop: '2px solid var(--border-strong)' }}>{fmt(view.total.totalTokens)}</td>
              {moneyCell(view.total, true)}
              <td className="mono" style={{ ...TD, borderTop: '2px solid var(--border-strong)' }}>100%</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  );
}

function gLabel(g: string) {
  return g === 'TEAM' ? '团队' : g === 'APP' ? '项目' : '成员';
}
