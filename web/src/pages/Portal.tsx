import { useEffect, useState } from 'react';
import { Modal, Input, Select, App, Tag } from 'antd';
import { PlusOutlined, KeyOutlined, CopyOutlined, CodeOutlined } from '@ant-design/icons';
import Field from '../components/Field';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

/**
 * 自助门户（1:1 对齐 prototype/pages/portal.html）：概览卡 + 密钥表格（签发明文一次性）
 * + 模型目录（能力/上下文 + 接入示例）。范围=本人 + 本人所属团队（FR-023~FR-026）。
 */
interface KeyRow {
  id: number; appId: number; name: string; keyDisplay: string; status: number;
  routeId?: number | null; ownerDisplay?: string | null; owner?: string | null;
  lastUsedAt?: string | null; createdAt?: string | null;
  qpmLimit?: number | null; concurrencyLimit?: number | null; dailyTokenQuota?: number | null;
}

const limitText = (k: KeyRow) => {
  if (!k.qpmLimit && !k.concurrencyLimit && !k.dailyTokenQuota) return null;
  const d = (k.dailyTokenQuota ?? 0) >= 1_000_000 ? `${+(k.dailyTokenQuota! / 1_000_000).toFixed(1)}M`
    : (k.dailyTokenQuota ?? 0) >= 1000 ? `${Math.round(k.dailyTokenQuota! / 1000)}k` : (k.dailyTokenQuota ?? '—');
  return `${k.qpmLimit ?? '—'}/${k.concurrencyLimit ?? '—'}/${d}`;
};
interface ProjectQuota { id: number; name: string; dailyTokenQuota: number; monthlyTokenQuota: number; }
interface PortalProject { id: number; name: string; teamName?: string | null; }
interface ModelRow { alias: string; name?: string | null; capability?: string | null; contextLength?: number | null; }
/** 我的申请行（批 3b）：状态流转自助可见；KEY_ISSUE 批准后一次性领取明文 */
interface MyApproval {
  id: number; type: 'KEY_ISSUE' | 'QUOTA_INCREASE'; appId: number; appName: string | null;
  status: string; claimed: boolean; payload: Record<string, unknown>;
  rejectReason: string | null; claimExpireAt: string | null; createdAt: string | null; decidedAt: string | null;
}
const APPROVAL_META: Record<string, { color: string; label: string }> = {
  PENDING: { color: 'var(--warning, #D97706)', label: '待审批' },
  APPROVED: { color: 'var(--success)', label: '已通过' },
  REJECTED: { color: 'var(--danger, #E11D48)', label: '已驳回' },
  CANCELLED: { color: 'var(--text-muted)', label: '已撤回' },
  EXPIRED: { color: 'var(--text-muted)', label: '已失效' },
};

export default function Portal() {
  const { message } = App.useApp();
  const [overview, setOverview] = useState<{ keyCount: number; projects: ProjectQuota[]; myUsage?: { monthRequests: number; monthTokens: number; monthCost: number } | null } | null>(null);
  const [keys, setKeys] = useState<KeyRow[]>([]);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [projects, setProjects] = useState<PortalProject[]>([]);
  const [models, setModels] = useState<ModelRow[]>([]);
  const [issueOpen, setIssueOpen] = useState(false);
  const [form, setForm] = useState({ projectId: null as number | null, name: '', qpm: '', conc: '', daily: '' });
  const [issued, setIssued] = useState<{ name: string; plaintext: string } | null>(null);
  const [samplesModal, setSamplesModal] = useState<ModelRow | null>(null);
  // 批 3b US2：提额申请（现值→目标值 + 理由；现值为不限的字段不适用）
  const [quotaModal, setQuotaModal] = useState<ProjectQuota | null>(null);
  const [quotaForm, setQuotaForm] = useState({ field: 'MONTHLY_QUOTA', desired: '', reason: '' });
  // 批 3b US1：我的申请（撤回在途单 / 领取已批接入的明文）
  const [myApprovals, setMyApprovals] = useState<MyApproval[]>([]);

  const load = async () => {
    const [ov, kp, pr, md, mine] = await Promise.all([
      api<{ keyCount: number; projects: ProjectQuota[]; myUsage?: { monthRequests: number; monthTokens: number; monthCost: number } | null }>('POST', '/portal/overview', {}),
      api<{ total: number; records: KeyRow[] }>('POST', '/portal/keys/page', { page, size }),
      api<PortalProject[]>('GET', '/portal/projects'),  // GET 白名单端点（fetchAllPages 走 POST 会 405，批2 潜伏缺陷浏览器实弹抓出）
      api<ModelRow[]>('POST', '/portal/models', {}),
      api<{ total: number; records: MyApproval[] }>('POST', '/portal/approvals/mine', { page: 1, size: 20 }),
    ]);
    setOverview(ov);
    setKeys(kp.records);
    setTotal(kp.total);
    setProjects(pr);
    setModels(md);
    setMyApprovals(mine.records ?? []);
  };
  useEffect(() => { load(); }, [page, size]);

  const issue = async () => {
    if (!form.projectId || !form.name.trim()) {
      message.warning('请选择归属项目并填写密钥名');
      return;
    }
    const out = await api<{ mode: 'ISSUED' | 'REQUEST'; key?: { plaintext: string; id: number; name: string; keyDisplay: string } | null; requestId?: number | null; message?: string | null }>('POST', '/portal/keys/issue', {
      appId: form.projectId, name: form.name.trim(),
      qpmLimit: form.qpm.trim() === '' ? null : Number(form.qpm),
      concurrencyLimit: form.conc.trim() === '' ? null : Number(form.conc),
      dailyTokenQuota: form.daily.trim() === '' ? null : Number(form.daily),
    });
    setIssueOpen(false);
    if (out.mode === 'REQUEST') {
      message.info(out.message ?? '已提交接入申请，待审批后领取');
      setIssueOpen(false);
      setForm({ projectId: null, name: '', qpm: '', conc: '', daily: '' });
      load();
      return;
    }
    setIssued({ name: form.name.trim(), plaintext: out.key?.plaintext ?? '' });
    setForm({ projectId: null, name: '', qpm: '', conc: '', daily: '' });
    load();
  };

  const toggleKey = async (k: KeyRow) => {
    await api('POST', '/portal/keys/status', { keyId: k.id, status: k.status === 1 ? 0 : 1 });
    message.success(k.status === 1 ? '密钥已禁用（≤1s 生效）' : '密钥已启用');
    load();
  };

  const deleteKey = async (k: KeyRow) => {
    await api('POST', '/portal/keys/delete', { id: k.id });
    message.success('密钥已删除（立即失效）');
    load();
  };

  const copy = (text: string) => {
    navigator.clipboard?.writeText(text);
    message.success('已复制');
  };

  const currentOf = (p: ProjectQuota, field: string) =>
    field === 'DAILY_QUOTA' ? p.dailyTokenQuota : p.monthlyTokenQuota;

  const submitQuota = async () => {
    if (!quotaModal) return;
    const desired = Number(quotaForm.desired);
    const current = currentOf(quotaModal, quotaForm.field);
    if (!quotaForm.desired.trim() || Number.isNaN(desired) || desired <= 0) {
      message.warning('请填写大于 0 的目标值');
      return;
    }
    if (desired <= current) {
      message.warning(`目标值须大于现值（${current.toLocaleString()}）；下调请联系管理员直接编辑`);
      return;
    }
    if (!quotaForm.reason.trim()) {
      message.warning('请填写申请理由');
      return;
    }
    await api('POST', '/approvals/quota-submit', {
      appId: quotaModal.id, field: quotaForm.field, desiredValue: desired, reason: quotaForm.reason.trim(),
    });
    setQuotaModal(null);
    setQuotaForm({ field: 'MONTHLY_QUOTA', desired: '', reason: '' });
    message.success('提额申请已提交，批准后即时生效（可在审批进度中查看）');
    load();  // 我的申请即时可见新单
  };

  const cancelApproval = async (r: MyApproval) => {
    await api('POST', '/portal/approvals/cancel', { id: r.id });
    message.success('申请已撤回');
    load();
  };

  const claimApproval = async (r: MyApproval) => {
    const out = await api<{ plaintext: string; name?: string | null }>('POST', '/portal/approvals/claim', { id: r.id });
    setIssued({ name: String(r.payload?.name ?? out.name ?? '审批签发'), plaintext: out.plaintext ?? '' });
    load();
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
      {/* 概览卡 */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: 12 }}>
        <div className="gw-card" style={{ padding: '16px 20px' }}>
          <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>我的密钥</div>
          <div style={{ fontSize: 26, fontWeight: 600, marginTop: 4 }}>{overview?.keyCount ?? '—'}</div>
        </div>
        <div className="gw-card" style={{ padding: '16px 20px' }} title="日账归属快照口径，滞后 ≤1 分钟">
          <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>本月用量</div>
          <div style={{ fontSize: 22, fontWeight: 600, marginTop: 4 }} className="mono">¥{(overview?.myUsage?.monthCost ?? 0).toFixed(2)}</div>
          <div style={{ fontSize: 11, color: 'var(--text-muted)' }} className="mono">
            {(overview?.myUsage?.monthTokens ?? 0).toLocaleString()} tokens · {(overview?.myUsage?.monthRequests ?? 0).toLocaleString()} 次
          </div>
        </div>
        {(overview?.projects ?? []).map((p) => (
          <div key={p.id} className="gw-card" style={{ padding: '16px 20px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{p.name} · 配额</div>
              {(p.dailyTokenQuota > 0 || p.monthlyTokenQuota > 0) && (
                <a onClick={() => { setQuotaForm({ field: p.monthlyTokenQuota > 0 ? 'MONTHLY_QUOTA' : 'DAILY_QUOTA', desired: '', reason: '' }); setQuotaModal(p); }}
                  style={{ color: 'var(--primary)', fontSize: 11, cursor: 'pointer' }} title="提交提额申请（批准后即时生效）">
                  申请提额
                </a>
              )}
            </div>
            <div style={{ fontSize: 14, fontWeight: 500, marginTop: 4 }}>
              日 {p.dailyTokenQuota === 0 ? '不限' : p.dailyTokenQuota.toLocaleString()}
              <span style={{ color: 'var(--text-muted)', fontWeight: 400, fontSize: 12 }}>
                {'  ·  月 '}{p.monthlyTokenQuota === 0 ? '不限' : p.monthlyTokenQuota.toLocaleString()}
              </span>
            </div>
          </div>
        ))}
        {(overview?.projects ?? []).length === 0 && (
          <div className="gw-card" style={{ padding: '16px 20px' }}>
            <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>所属团队暂无启用项目——联系管理员分配</div>
          </div>
        )}
      </div>

      {/* 密钥表格 */}
      <div className="gw-card" style={{ overflowX: 'auto' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '14px 16px' }}>
          <span style={{ fontWeight: 500 }}>我的密钥</span>
          <button className="btn-primary" onClick={() => { setForm({ projectId: projects[0]?.id ?? null, name: '', qpm: '', conc: '', daily: '' }); setIssueOpen(true); }}>
            <PlusOutlined style={{ marginRight: 6 }} />签发密钥
          </button>
        </div>
        <table style={{ minWidth: 720 }}>
          <thead>
            <tr>
              {['状态', '名称', '密钥', '归属', '限额', '最近使用', '创建', '操作'].map((h) => (
                <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {keys.map((k) => (
              <tr key={k.id}>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                  <span className="badge" style={{ borderColor: k.status ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: k.status ? 'var(--success)' : 'var(--text-muted)' }}>
                    {k.status ? '启用' : '停用'}
                  </span>
                </td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontWeight: 500 }}>{k.name}</td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{k.keyDisplay}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{k.ownerDisplay ?? k.owner ?? '—'}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                  {limitText(k)
                    ? <span className="badge mono" style={{ borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)', fontSize: 11 }}>{limitText(k)}</span>
                    : <span style={{ color: 'var(--text-muted)', fontSize: 11 }}>不设限</span>}
                </td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', color: 'var(--text-muted)', fontSize: 12 }}>{k.lastUsedAt ? String(k.lastUsedAt).slice(0, 16).replace('T', ' ') : '—'}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', color: 'var(--text-muted)', fontSize: 12 }}>{k.createdAt ? String(k.createdAt).slice(0, 10) : '—'}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                  <button className="btn-ghost" onClick={() => toggleKey(k)}
                    title={k.status ? '停用' : '启用'}
                    style={{ fontSize: 12, padding: '4px 8px', color: k.status ? 'var(--warning, #D97706)' : 'var(--success)' }}>
                    {k.status ? '停用' : '启用'}
                  </button>
                  <button className="btn-ghost" onClick={() => deleteKey(k)} title="删除"
                    style={{ fontSize: 12, padding: '4px 8px', color: 'var(--danger, #E11D48)' }}>删除</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {keys.length === 0 && (
          <EmptyState icon="fa-key" title="尚无密钥" hint="点击右上角「签发密钥」开始接入" />
        )}
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      {/* 我的申请（批 3b）：状态自助可见；在途可撤回；已批接入单一次性领取明文 */}
      {myApprovals.length > 0 && (
        <div className="gw-card" style={{ overflowX: 'auto' }}>
          <div style={{ padding: '14px 16px', fontWeight: 500 }}>我的申请</div>
          <table style={{ minWidth: 640 }}>
            <thead>
              <tr>
                {['类型', '项目', '内容', '状态', '提交时间', '操作'].map((h) => (
                  <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {myApprovals.map((r) => {
                const meta = APPROVAL_META[r.status] ?? { color: 'var(--text-muted)', label: r.status };
                const claimable = r.type === 'KEY_ISSUE' && r.status === 'APPROVED' && !r.claimed;
                return (
                  <tr key={r.id}>
                    <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>
                      {r.type === 'KEY_ISSUE' ? '接入申请' : '提额申请'}
                    </td>
                    <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{r.appName ?? `#${r.appId}`}</td>
                    <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5 }}>
                      {r.type === 'KEY_ISSUE'
                        ? String(r.payload?.name ?? '—')
                        : `${String(r.payload?.field ?? '')} ${typeof r.payload?.currentValue === 'number' ? r.payload.currentValue.toLocaleString() : ''} → ${typeof r.payload?.desiredValue === 'number' ? r.payload.desiredValue.toLocaleString() : ''}`}
                    </td>
                    <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                      <span className="badge" style={{ borderColor: meta.color, color: meta.color }} title={r.status === 'REJECTED' && r.rejectReason ? `驳回理由：${r.rejectReason}` : (claimable && r.claimExpireAt ? `领取截止 ${String(r.claimExpireAt).slice(0, 16).replace('T', ' ')}` : undefined)}>
                        {claimable ? '待领取' : meta.label}
                      </span>
                    </td>
                    <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', color: 'var(--text-muted)', fontSize: 12 }}>
                      {r.createdAt ? String(r.createdAt).slice(0, 16).replace('T', ' ') : '—'}
                    </td>
                    <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                      {claimable && (
                        <button className="btn-primary" onClick={() => claimApproval(r)} title="明文仅展示一次"
                          style={{ fontSize: 12, padding: '4px 10px' }}>
                          <KeyOutlined style={{ marginRight: 4 }} />领取密钥
                        </button>
                      )}
                      {r.status === 'PENDING' && (
                        <button className="btn-ghost" onClick={() => cancelApproval(r)} title="撤回在途申请"
                          style={{ fontSize: 12, padding: '4px 8px', color: 'var(--text-muted)' }}>撤回</button>
                      )}
                      {!claimable && r.status !== 'PENDING' && (
                        <span style={{ color: 'var(--text-muted)', fontSize: 12 }}>—</span>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* 模型目录 */}
      <div className="gw-card" style={{ overflowX: 'auto' }}>
        <div style={{ padding: '14px 16px', fontWeight: 500 }}>可用模型</div>
        <table style={{ minWidth: 640 }}>
          <thead>
            <tr>
              {['别名', '链路', '能力', '上下文', '接入'].map((h) => (
                <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {models.map((m) => (
              <tr key={m.alias}>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{m.alias}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{m.name ?? '—'}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                  <Tag style={{ marginInlineEnd: 0, fontSize: 11 }}>{m.capability ?? 'chat'}</Tag>
                </td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>
                  {m.contextLength ? `${Math.round(m.contextLength / 1000)}k` : '—'}
                </td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                  <a onClick={() => copy(m.alias)} style={{ color: 'var(--primary)', fontSize: 12, cursor: 'pointer' }}>
                    <CopyOutlined style={{ marginRight: 4 }} />复制别名
                  </a>
                  <a onClick={() => setSamplesModal(m)} style={{ color: 'var(--primary)', fontSize: 12, cursor: 'pointer', marginLeft: 12 }}>
                    <CodeOutlined style={{ marginRight: 4 }} />接入示例
                  </a>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {models.length === 0 && <EmptyState icon="fa-cubes" title="暂无可用模型" hint="管理员启用路由后此处展示" />}
      </div>

      {/* 签发弹窗 */}
      <Modal open={issueOpen} title="签发密钥" onCancel={() => setIssueOpen(false)} onOk={issue} okText="签发" cancelText="取消" width={440}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="归属项目" en="projectId" required hint="仅本人所属团队的项目">
          <Select style={{ width: '100%' }} placeholder="选择项目" value={form.projectId}
            onChange={(v) => setForm({ ...form, projectId: v as number })}
            options={projects.map((p) => ({ value: p.id, label: `${p.name}${p.teamName ? `（${p.teamName}）` : ''}` }))} />
        </Field>
        <Field label="密钥名称" en="name" required>
          <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="my-key" className="mono" />
        </Field>
        <div style={{ display: 'flex', gap: 10, marginTop: 12 }}>
          <Field label="限额 QPM" en="qpm_limit" hint="清空=不设限">
            <Input value={form.qpm} onChange={(e) => setForm({ ...form, qpm: e.target.value })} placeholder="—" />
          </Field>
          <Field label="并发" en="concurrency_limit" hint="清空=不设限">
            <Input value={form.conc} onChange={(e) => setForm({ ...form, conc: e.target.value })} placeholder="—" />
          </Field>
          <Field label="日 token" en="daily_token_quota" hint="清空=不设限">
            <Input value={form.daily} onChange={(e) => setForm({ ...form, daily: e.target.value })} placeholder="—" />
          </Field>
        </div>
        <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 8 }}>限额与项目级约束同时生效，以更严者拒；后续可在密钥表格调整。</div>
      </Modal>

      {/* 明文一次性 */}
      <Modal open={!!issued} title={<span>签发成功 · {issued?.name}</span>} onCancel={() => setIssued(null)} footer={null} width={520}>
        <div className="ok-strip" style={{ background: 'rgba(5,150,105,.08)', border: '1px solid rgba(5,150,105,.3)', borderRadius: 8, padding: '10px 12px', marginBottom: 10 }}>
          <span className="mono" style={{ fontSize: 13, wordBreak: 'break-all' }}>{issued?.plaintext}</span>
        </div>
        <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 10 }}>
          明文仅展示一次，请立即复制保存。数据面调用：<code className="mono">Authorization: Bearer {'{'}密钥{'}'}</code>
        </div>
        <button className="btn-primary" style={{ width: '100%', justifyContent: 'center' }} onClick={() => copy(issued?.plaintext ?? '')}>
          <KeyOutlined style={{ marginRight: 6 }} />复制明文
        </button>
      </Modal>

      {/* 接入示例 */}
      <Modal open={!!samplesModal} title={<span>接入示例 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{samplesModal?.alias}</span></span>}
        onCancel={() => setSamplesModal(null)} footer={null} width={640}>
        <pre className="mono" style={{ background: 'var(--bg-surface, #F1F5F9)', border: '1px solid var(--border)', borderRadius: 10, padding: 14, fontSize: 12, overflowX: 'auto' }}>
{`curl ${window.location.origin}/v1/chat/completions \\
  -H "Authorization: Bearer $LLM_GW_KEY" \\
  -H "Content-Type: application/json" \\
  -d '{"model": "${samplesModal?.alias ?? ''}", "messages": [{"role":"user","content":"你好"}]}'`}
        </pre>
        <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
          OpenAI SDK 换 base_url 即可直连：<code className="mono">base_url = {window.location.origin}/v1</code>
        </div>
      </Modal>

      {/* 批 3b US2：提额申请（现值只读 → 目标值 + 理由；现值为不限的字段禁选） */}
      <Modal open={!!quotaModal} title={`申请提额 · ${quotaModal?.name ?? ''}`} onCancel={() => setQuotaModal(null)}
        onOk={submitQuota} okText="提交申请" cancelText="取消" width={460}>
        <Field label="提额字段" en="field" required hint="现值为「不限」的字段无需提额">
          <Select style={{ width: '100%' }} value={quotaForm.field}
            onChange={(v) => setQuotaForm({ ...quotaForm, field: v as string })}
            options={[
              { value: 'MONTHLY_QUOTA', label: `月 token 配额（现值 ${quotaModal && quotaModal.monthlyTokenQuota > 0 ? quotaModal.monthlyTokenQuota.toLocaleString() : '不限'}）`, disabled: !quotaModal || quotaModal.monthlyTokenQuota <= 0 },
              { value: 'DAILY_QUOTA', label: `日 token 配额（现值 ${quotaModal && quotaModal.dailyTokenQuota > 0 ? quotaModal.dailyTokenQuota.toLocaleString() : '不限'}）`, disabled: !quotaModal || quotaModal.dailyTokenQuota <= 0 },
            ]} />
        </Field>
        <Field label="目标值" en="desired_value" required hint={quotaModal ? `须大于现值 ${currentOf(quotaModal, quotaForm.field).toLocaleString()}` : undefined}>
          <Input value={quotaForm.desired} onChange={(e) => setQuotaForm({ ...quotaForm, desired: e.target.value })} placeholder="如 3000000" className="mono" />
        </Field>
        <Field label="申请理由" en="reason" required hint="审批人可见，请说明业务背景">
          <Input value={quotaForm.reason} onChange={(e) => setQuotaForm({ ...quotaForm, reason: e.target.value })} placeholder="如：新业务上线，预计月用量增至 3M tokens" />
        </Field>
        <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>
          提交后进入待批状态（同字段在途申请去重）；批准后配额即时更新，可在审批进度查看状态。
        </div>
      </Modal>
    </div>
  );
}
