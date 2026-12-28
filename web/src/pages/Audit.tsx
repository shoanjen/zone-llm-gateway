import { useCallback, useEffect, useState } from 'react';
import { App as AntApp, Input, Modal, Select } from 'antd';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';
import { downloadFile } from '../api/client';

/**
 * 操作审计页（批 4，1:1 对齐 prototype/pages/audit.html）：筛选六控件 + 时间倒序列表
 * （结果色标 / SYSTEM 徽标）+ 明细弹层（掩码全文 + traceId 平台互查提示 + 只读无改删）+ CSV 导出。
 * 仅平台管理员/只读可见（Shell 菜单矩阵 + 后端 @RequireRole 双闸）。
 */

interface AuditRow {
  id: number; createdAt: string; actorName: string; actorKind: string; actorMemberId: number | null;
  action: string; resourceType: string; resourceId: string | null;
  summaryBrief: string; result: 'OK' | 'FAIL'; code: string | null; traceId: string | null;
}
interface AuditDetail extends AuditRow {
  summary: string; clientIp: string | null; reqId: string | null;
}

/** 批 4 US4：认证动作中文标签（列表/明细复用；未映射动作显示原名） */
const ACTION_LABELS: Record<string, string> = {
  login_success: '登录成功', login_fail: '登录失败', lockout_triggered: '触发锁定',
  logout: '主动登出', session_revoked: '会话吊销（强制下线）',
};
const actionLabel = (a: string) => ACTION_LABELS[a] ?? a;

const RESULT_META: Record<string, { color: string; label: string }> = {
  OK: { color: 'var(--success)', label: '成功' },
  FAIL: { color: 'var(--danger, #E11D48)', label: '失败' },
};

const fmtTime = (v: string | null) => (v ? String(v).slice(0, 23).replace('T', ' ') : '—');

export default function Audit() {
  const { message } = AntApp.useApp();
  const [rows, setRows] = useState<AuditRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(20);
  const [filters, setFilters] = useState<{ from?: string; to?: string; actor?: string; action?: string; resourceType?: string; result?: string; keyword?: string }>({});
  const [detail, setDetail] = useState<AuditDetail | null>(null);
  const [exporting, setExporting] = useState(false);

  const load = useCallback(async () => {
    const out = await api<{ records: AuditRow[]; total: number }>('POST', '/audit/page', {
      page, size, ...Object.fromEntries(Object.entries(filters).filter(([, v]) => v !== undefined && v !== '')),
    });
    setRows(out.records ?? []);
    setTotal(out.total ?? 0);
  }, [page, size, filters]);

  useEffect(() => { load(); }, [load]);

  const openDetail = async (r: AuditRow) => {
    const d = await api<AuditDetail>('POST', '/audit/detail', { id: r.id });
    setDetail(d);
  };

  const doExport = async () => {
    setExporting(true);
    try {
      await downloadFile('/audit/export.csv?page=1&size=100'
        + Object.entries(filters).filter(([, v]) => v !== undefined && v !== '')
          .map(([k, v]) => `&${k}=${encodeURIComponent(String(v))}`).join(''),
        'operation-audit.csv');
    } finally {
      setExporting(false);
    }
  };

  const setF = (patch: Partial<typeof filters>) => { setFilters({ ...filters, ...patch }); setPage(1); };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      <div className="gw-card">
        <div style={{ display: 'flex', gap: 10, alignItems: 'center', padding: '12px 16px', flexWrap: 'wrap', borderBottom: '1px solid var(--border)' }}>
          <Select style={{ width: 130 }} placeholder="时间范围" value={filters.from && filters.to ? 'custom' : 'all'}
            onChange={(v) => {
              if (v === 'all') { setF({ from: undefined, to: undefined }); return; }
              const days = v === '24h' ? 1 : v === '7d' ? 7 : 30;
              const to = new Date(); const fromD = new Date(to.getTime() - days * 86_400_000);
              setF({ from: fromD.toISOString().slice(0, 19), to: to.toISOString().slice(0, 19) });
            }}
            options={[{ value: 'all', label: '全部时间' }, { value: '24h', label: '近 24 小时' }, { value: '7d', label: '近 7 天' }, { value: '30d', label: '近 30 天' }]} />
          <Input style={{ width: 140 }} placeholder="操作者" value={filters.actor ?? ''}
            onChange={(e) => setF({ actor: e.target.value })} />
          <Input style={{ width: 150 }} placeholder="动作（create_app…）" className="mono" value={filters.action ?? ''}
            onChange={(e) => setF({ action: e.target.value })} />
          <Select style={{ width: 130 }} placeholder="资源类型" value={filters.resourceType ?? ''} allowClear
            onChange={(v) => setF({ resourceType: v ?? undefined })}
            options={['app', 'api_key', 'channel', 'route', 'provider', 'team', 'member', 'identity_source', 'budget', 'approval', 'auth'].map((v) => ({ value: v, label: v }))} />
          <Select style={{ width: 100 }} placeholder="结果" value={filters.result ?? ''} allowClear
            onChange={(v) => setF({ result: v ?? undefined })}
            options={[{ value: 'OK', label: '成功' }, { value: 'FAIL', label: '失败' }]} />
          <Input style={{ width: 200 }} className="mono" placeholder="关键词：资源 id / IP / 摘要…" value={filters.keyword ?? ''}
            onChange={(e) => setF({ keyword: e.target.value })} />
          <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>仅平台管理员/只读可见 · 服务端分页 · 时间倒序</span>
          <button className="btn-primary" onClick={doExport} disabled={exporting}
            style={{ marginLeft: 'auto', fontSize: 12, padding: '6px 12px', display: 'inline-flex', alignItems: 'center', gap: 6 }}
            title="导出当前筛选结果 CSV（导出动作自身亦留痕）">
            <i className="fa-solid fa-file-arrow-down" />导出 CSV
          </button>
        </div>
        <div className="gw-card" style={{ overflowX: 'auto', border: 'none', boxShadow: 'none' }}>
          <table style={{ minWidth: 1020 }}>
            <thead><tr>
              {['时间', '操作者', '动作', '资源', '摘要', '结果', 'traceId'].map((h) => (
                <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
              ))}
            </tr></thead>
            <tbody>
              {rows.map((r) => {
                const meta = RESULT_META[r.result] ?? { color: 'var(--text-muted)', label: r.result };
                return (
                  <tr key={r.id} onClick={() => openDetail(r)} style={{ cursor: 'pointer' }} title="查看明细">
                    <td className="mono" style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>{fmtTime(r.createdAt)}</td>
                    <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                      {r.actorKind === 'SYSTEM'
                        ? <span title="系统作业（无真实成员）" style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 11, color: 'var(--violet, #7C3AED)', background: 'rgba(124,58,237,.08)', border: '1px solid rgba(124,58,237,.3)', borderRadius: 999, padding: '1px 9px' }}>
                          <i className="fa-solid fa-robot" />{r.actorName}
                        </span>
                        : <span>{r.actorName}{r.code === null && r.actorMemberId != null ? '' : ''}</span>}
                    </td>
                    <td className="mono" style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5, whiteSpace: 'nowrap' }}
                      title={r.action}>{actionLabel(r.action)}</td>
                    <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                      <span className="badge" style={{ borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)' }}>{r.resourceType}</span>
                      {r.resourceId && <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', marginLeft: 6 }}>{r.resourceId}</span>}
                    </td>
                    <td className="mono" title={r.summaryBrief} style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-secondary)', maxWidth: 380, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{r.summaryBrief}</td>
                    <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                      <span className="badge" style={{ borderColor: meta.color, color: meta.color }}>{meta.label}</span>
                    </td>
                    <td className="mono" style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, whiteSpace: 'nowrap' }}>
                      {r.traceId
                        ? <span style={{ color: 'var(--primary)' }} title="日志平台按 trace 互查（Grafana）">{r.traceId}</span>
                        : <span style={{ color: 'var(--text-muted)' }}>—</span>}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          {rows.length === 0 && <EmptyState icon="fa-shield-halved" title="没有命中条目" hint="调整筛选或扩大时间范围" />}
        </div>
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      <div className="info-strip" style={{ background: 'rgba(8,145,178,.06)', border: '1px solid rgba(8,145,178,.3)', color: 'var(--cyan)', borderRadius: 8, padding: '8px 12px', fontSize: 11.5, margin: 0 }}>
        <i className="fa-solid fa-shield-halved" style={{ marginRight: 6 }} />
        只增不改不删（合规台账）；敏感载荷双层掩码；审计故障不阻断业务（丢弃计数入监控快照 droppedAudits）；保留期默认 180 天自动清理。
      </div>

      <Modal open={!!detail} title={`审计明细 · ${actionLabel(detail?.action ?? '')} #${detail?.id ?? ''}`} onCancel={() => setDetail(null)} footer={null} width={620}>
        <div style={{ display: 'grid', gridTemplateColumns: '96px 1fr', gap: '8px 12px', fontSize: 12.5, marginBottom: 12 }}>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>时间</span><span className="mono" style={{ wordBreak: 'break-all' }}>{fmtTime(detail?.createdAt ?? null)}</span>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>操作者</span>
          <span style={{ wordBreak: 'break-all' }}>{detail?.actorName}
            {detail?.actorKind === 'SYSTEM' && <span className="badge" style={{ borderColor: 'rgba(124,58,237,.3)', color: 'var(--violet, #7C3AED)', marginLeft: 6 }}>SYSTEM</span>}
            {detail?.actorMemberId != null && <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', marginLeft: 6 }}>memberId={detail.actorMemberId}</span>}
          </span>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>动作 / 资源</span>
          <span className="mono" style={{ wordBreak: 'break-all', fontSize: 11.5 }}>{detail?.action} · {detail?.resourceType} {detail?.resourceId ?? ''}</span>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>结果</span>
          <span>{detail && (RESULT_META[detail.result]?.label ?? detail.result)}{detail?.code && <span className="mono" style={{ color: 'var(--danger, #E11D48)', marginLeft: 8 }}>{detail.code}</span>}</span>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>traceId</span>
          <span className="mono" style={{ wordBreak: 'break-all' }}>{detail?.traceId ?? '—'} <span style={{ color: 'var(--cyan)', cursor: 'pointer' }} title="日志平台按 traceId 互查该次调用全链路（Grafana）">↗ 平台互查</span></span>
          <span style={{ color: 'var(--text-muted)', fontSize: 11.5 }}>reqId / IP</span>
          <span className="mono" style={{ wordBreak: 'break-all' }}>{detail?.reqId ?? '—'} · {detail?.clientIp ?? '—'}</span>
        </div>
        <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 5 }}>载荷摘要（掩码后全文）<span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginLeft: 6 }}>masked summary</span></div>
        <div className="mono" style={{ background: 'var(--bg-surface, #F1F5F9)', border: '1px solid var(--border)', borderRadius: 8, padding: '10px 12px', fontSize: 11.5, wordBreak: 'break-all', whiteSpace: 'pre-wrap', maxHeight: 220, overflowY: 'auto' }}>
          {detail?.summary ?? '—'}
        </div>
        <div style={{ background: 'rgba(8,145,178,.06)', border: '1px solid rgba(8,145,178,.3)', color: 'var(--cyan)', borderRadius: 8, padding: '8px 12px', fontSize: 11.5, marginTop: 12 }}>
          <i className="fa-solid fa-fingerprint" style={{ marginRight: 6 }} />
          导出 CSV 与本页同筛选同口径；本页只读——无编辑/删除入口（合规台账只增不改）。
        </div>
      </Modal>
    </div>
  );
}
