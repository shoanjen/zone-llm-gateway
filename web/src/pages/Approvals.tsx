import { useCallback, useEffect, useState } from 'react';
import { App, Input, Modal, Select, Segmented } from 'antd';
import Field from '../components/Field';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

/**
 * 审批台（批 3b，1:1 对齐 prototype/pages/approvals.html）：待批/已处理双 Tab + 类型筛选；
 * 批准=确认弹层（接入展示领取语义、提额展示现值→目标值）；驳回理由必填。
 */

interface ApprovalRow {
  id: number; type: 'KEY_ISSUE' | 'QUOTA_INCREASE';
  appId: number; appName: string | null; teamId: number;
  applicantMemberId: number; applicantName: string;
  status: string; claimed: boolean;
  payload: Record<string, unknown>;
  approverName: string | null; decidedAt: string | null; rejectReason: string | null;
  claimExpireAt: string | null; createdAt: string | null;
}

const STATUS_META: Record<string, { color: string; label: string }> = {
  PENDING: { color: 'var(--warning, #D97706)', label: '待审批' },
  APPROVED: { color: 'var(--success)', label: '已通过' },
  REJECTED: { color: 'var(--danger)', label: '已驳回' },
  CANCELLED: { color: 'var(--text-muted)', label: '已撤回' },
  EXPIRED: { color: 'var(--text-muted)', label: '已失效' },
};

const fmtNum = (v: unknown) => (typeof v === 'number' ? v.toLocaleString() : String(v ?? '—'));

function payloadBrief(r: ApprovalRow) {
  if (r.type === 'KEY_ISSUE') {
    const p = r.payload;
    const lim = [p.qpmLimit, p.concurrencyLimit, p.dailyTokenQuota].some((x) => x != null)
      ? ` · 限额 ${p.qpmLimit ?? '—'}/${p.concurrencyLimit ?? '—'}/${p.dailyTokenQuota ?? '—'}` : ' · 不设限';
    return <span className="mono" style={{ fontSize: 11.5 }}>{String(p.name ?? '')}{lim}</span>;
  }
  const p = r.payload;
  return (
    <span className="mono" style={{ fontSize: 11.5, display: 'inline-flex', gap: 6, alignItems: 'center' }}>
      <span style={{ color: 'var(--text-muted)' }}>{String(p.field)} {fmtNum(p.currentValue)}</span>
      <i className="fa-solid fa-arrow-right" style={{ fontSize: 10, color: 'var(--primary)' }} />
      <span style={{ color: 'var(--primary)', fontWeight: 600 }}>{fmtNum(p.desiredValue)}</span>
    </span>
  );
}

export default function Approvals() {
  const { message, modal } = App.useApp();
  const [tab, setTab] = useState<'pending' | 'decided'>('pending');
  const [type, setType] = useState<string>('');
  const [rows, setRows] = useState<ApprovalRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [rejecting, setRejecting] = useState<ApprovalRow | null>(null);
  const [reason, setReason] = useState('');
  const [approving, setApproving] = useState<ApprovalRow | null>(null);

  const load = useCallback(async () => {
    const out = await api<{ records: ApprovalRow[]; total: number }>('POST', '/approvals/page', {
      page, size, type: type || undefined, status: tab === 'pending' ? 'PENDING' : undefined,
    });
    setRows(out.records ?? []);
    setTotal(out.total ?? 0);
  }, [page, size, type, tab]);

  useEffect(() => { load(); }, [load]);

  const doApprove = async (r: ApprovalRow) => {
    await api('POST', '/approvals/approve', { id: r.id });
    message.success(r.type === 'KEY_ISSUE' ? '已批准：待申请人领取（7 天窗口）' : '已批准：配额/预算即时生效');
    setApproving(null);
    load();
  };

  const doReject = async () => {
    if (!rejecting) return;
    if (!reason.trim()) { message.warning('驳回理由必填'); return; }
    await api('POST', '/approvals/reject', { id: rejecting.id, reason: reason.trim() });
    message.success('已驳回');
    setRejecting(null);
    setReason('');
    load();
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
        <Segmented value={tab} onChange={(v) => { setTab(v as 'pending' | 'decided'); setPage(1); }}
          options={[{ label: '待审批', value: 'pending' }, { label: '已处理', value: 'decided' }]} />
        <Select style={{ width: 140 }} value={type} onChange={(v) => { setType(v); setPage(1); }}
          options={[{ value: '', label: '全部类型' }, { value: 'KEY_ISSUE', label: '接入' }, { value: 'QUOTA_INCREASE', label: '提额' }]} />
        <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>团队管理员限本团队 · 平台管理员/只读全量</span>
      </div>

      <div className="gw-card" style={{ overflowX: 'auto' }}>
        <table style={{ minWidth: 900 }}>
          <thead><tr>
            {['类型', '项目', '申请人', '申请内容', tab === 'decided' ? '状态' : '提交', tab === 'decided' ? '审批' : '操作'].map((h) => (
              <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
            ))}
          </tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)' }}>
                  <span className="badge" style={{ borderColor: r.type === 'KEY_ISSUE' ? 'rgba(79,70,229,.4)' : 'rgba(8,145,178,.4)', color: r.type === 'KEY_ISSUE' ? 'var(--primary)' : 'var(--info)' }}>
                    {r.type === 'KEY_ISSUE' ? '接入' : '提额'}
                  </span>
                </td>
                <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)' }}>{r.appName ?? `#${r.appId}`}</td>
                <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)' }}>{r.applicantName}</td>
                <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)' }}>{payloadBrief(r)}</td>
                {tab === 'pending' ? (
                  <>
                    <td className="mono" style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)' }}>
                      {r.createdAt ? String(r.createdAt).slice(5, 16).replace('T', ' ') : '—'}
                    </td>
                    <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                      <button className="btn-ghost" title="批准" onClick={() => setApproving(r)} style={{ fontSize: 12, padding: '4px 8px', color: 'var(--success)' }}>
                        <i className="fa-solid fa-check" />
                      </button>
                      <button className="btn-ghost" title="驳回" onClick={() => { setRejecting(r); setReason(''); }} style={{ fontSize: 12, padding: '4px 8px', color: 'var(--danger)' }}>
                        <i className="fa-solid fa-xmark" />
                      </button>
                    </td>
                  </>
                ) : (
                  <>
                    <td style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)' }}>
                      <span className="badge" style={{ borderColor: STATUS_META[r.status]?.color, color: STATUS_META[r.status]?.color }}>
                        {STATUS_META[r.status]?.label ?? r.status}
                      </span>
                      {r.type === 'KEY_ISSUE' && r.status === 'APPROVED' && (
                        <span className="badge" style={{ marginLeft: 4, borderColor: r.claimed ? 'rgba(5,150,105,.4)' : 'rgba(217,119,6,.4)', color: r.claimed ? 'var(--success)' : 'var(--warning, #D97706)' }}>
                          {r.claimed ? '已领取' : '待领取'}
                        </span>
                      )}
                    </td>
                    <td className="mono" style={{ padding: '10px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)' }}
                      title={r.rejectReason ?? ''}>
                      {r.approverName ?? '—'}{r.decidedAt ? ` · ${String(r.decidedAt).slice(5, 16).replace('T', ' ')}` : ''}
                    </td>
                  </>
                )}
              </tr>
            ))}
          </tbody>
        </table>
        {rows.length === 0 && <EmptyState icon="fa-clipboard-check" title={tab === 'pending' ? '没有待批申请' : '暂无已处理记录'} />}
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      <Modal open={!!approving} title={`批准${approving?.type === 'KEY_ISSUE' ? '接入' : '提额'}申请 · ${approving?.applicantName ?? ''}`}
        onCancel={() => setApproving(null)} onOk={() => approving && doApprove(approving)} okText="确认批准" cancelText="取消" width={460}>
        {approving?.type === 'KEY_ISSUE' ? (
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', lineHeight: 1.8 }}>
            批准后<b>不立即发钥</b>：申请人需在 7 天内于门户自行领取，领取时刻才执行签发并一次性展示明文。
            <div className="mono" style={{ marginTop: 8, background: 'var(--bg-surface)', borderRadius: 8, padding: '8px 12px', fontSize: 11.5 }}>
              {String(approving.payload.name ?? '')} · 限额 {String(approving.payload.qpmLimit ?? '—')}/{String(approving.payload.concurrencyLimit ?? '—')}/{String(approving.payload.dailyTokenQuota ?? '—')}
            </div>
          </div>
        ) : (
          <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
            <Field label="变更预览" en="current → desired">
              <div className="mono" style={{ background: 'var(--bg-surface)', borderRadius: 8, padding: '8px 12px', fontSize: 12 }}>
                {String(approving?.payload.field)} {fmtNum(approving?.payload.currentValue)} → <b style={{ color: 'var(--primary)' }}>{fmtNum(approving?.payload.desiredValue)}</b>
              </div>
            </Field>
            <div style={{ marginTop: 6, fontSize: 11, color: 'var(--text-muted)' }}>批准后字段即时更新并生效于治理判定（预算类联动状态灯/硬停）。</div>
          </div>
        )}
      </Modal>

      <Modal open={!!rejecting} title={`驳回申请 · ${rejecting?.applicantName ?? ''}`} onCancel={() => setRejecting(null)}
        onOk={doReject} okText="确认驳回" okButtonProps={{ danger: true }} cancelText="取消" width={440}>
        <Field label="驳回理由" en="reason" required hint="展示给申请人；记录审批人与时间">
          <Input.TextArea rows={3} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="写清楚缺什么、何时可再来" />
        </Field>
      </Modal>
    </div>
  );
}
