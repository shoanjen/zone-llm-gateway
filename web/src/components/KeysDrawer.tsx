import { useEffect, useState } from 'react';
import { Drawer, Input, App, Segmented, Modal, Select } from 'antd';
import { KeyOutlined, PlusOutlined } from '@ant-design/icons';
import Pager from './Pager';
import Field from './Field';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

export interface KeyRow {
  id: number; appId: number; name: string; keyDisplay: string; status: number;
  routeId?: number | null; routeAlias?: string | null; routeName?: string | null; owner?: string | null;
  ownerMemberId?: number | null; ownerDisplay?: string | null; issuedBy?: string | null;
  lastUsedAt?: string; createdAt?: string;
  qpmLimit?: number | null; concurrencyLimit?: number | null; dailyTokenQuota?: number | null;
}

const limitText = (k: KeyRow) => {
  if (!k.qpmLimit && !k.concurrencyLimit && !k.dailyTokenQuota) return null;
  const d = (k.dailyTokenQuota ?? 0) >= 1_000_000 ? `${+(k.dailyTokenQuota! / 1_000_000).toFixed(1)}M`
    : (k.dailyTokenQuota ?? 0) >= 1000 ? `${Math.round(k.dailyTokenQuota! / 1000)}k` : (k.dailyTokenQuota ?? '—');
  return `${k.qpmLimit ?? '—'}/${k.concurrencyLimit ?? '—'}/${d}`;
};

/** 单应用密钥工作台（规模化治理）：搜索 + 状态筛选 + 后端分页 + 路由改绑/启停/删除/签发。 */
export default function KeysDrawer({ app, routes, open, onClose, onIssue, onBind, onChanged, refreshTick = 0 }: {
  app: AppLite;
  routes: Array<{ id: number; alias: string }>;
  open: boolean;
  onClose: () => void;
  onIssue: (a: AppLite) => void;
  onBind: (key: KeyRow) => void;
  onChanged: () => void;
  /** 父组件通知刷新（如抽屉内签发密钥后） */
  refreshTick?: number;
}) {
  const [rows, setRows] = useState<KeyRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [keyword, setKeyword] = useState('');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 1 | 0>('all');
  const [loading, setLoading] = useState(false);
  const [ownerModal, setOwnerModal] = useState<{ keyId: number; keyName: string } | null>(null);
  const [limitModal, setLimitModal] = useState<{ keyId: number; keyName: string } | null>(null);
  const [limitForm, setLimitForm] = useState({ qpm: '', conc: '', daily: '' });
  const [ownerInput, setOwnerInput] = useState('');
  const [memberOptions, setMemberOptions] = useState<Array<{ id: number; username: string; name: string }>>([]);
  const { message } = App.useApp();

  useEffect(() => {
    if (!open) return;
    setPage(1); setKeyword(''); setSearch(''); setStatusFilter('all');
  }, [open, app.id]);

  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    if (!open) return;
    setLoading(true);
    try {
      const out = await api<{ total: number; records: KeyRow[] }>('POST', '/apps/keys/page', {
        appId: app.id,
        page,
        size,
        keyword: search || undefined,
        status: statusFilter === 'all' ? undefined : statusFilter,
      });
      setRows(out.records);
      setTotal(out.total);
    } finally {
      setLoading(false);
    }
  };
  useEffect(() => { load(); }, [open, page, size, search, statusFilter]);
  // 抽屉内签发密钥后由父组件通知刷新行
  useEffect(() => { if (open && refreshTick > 0) load(); }, [refreshTick]);

  const toggleKey = async (k: KeyRow) => {
    await api('POST', '/keys/status', { keyId: k.id, status: k.status === 1 ? 0 : 1 });
    message.success(k.status === 1 ? '密钥已禁用（≤1s 生效）' : '密钥已启用');
    load();
    onChanged();
  };

  const removeKey = async (k: KeyRow) => {
    await api('POST', '/keys/delete', { id: k.id });
    message.success('已删除');
    load();
    onChanged();
  };

  const saveOwner = async () => {
    if (!ownerModal || !ownerInput) { message.warning('请选择归属成员'); return; }
    await api('POST', '/keys/owner', { keyId: ownerModal.keyId, owner: String(ownerInput) });
    setOwnerModal(null);
    message.success('密钥已移交（历史用量保留原归属）');
    load();
    onChanged();
  };

  const routeBadge = (k: KeyRow) => {
    const label = k.routeName && k.routeName !== k.routeAlias ? `${k.routeName}（${k.routeAlias}）` : k.routeAlias;
    return k.routeAlias ? (
      <span className="mono" style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 10, color: 'var(--primary)', background: 'var(--brand-light)', border: '1px solid var(--brand-border)', borderRadius: 5, padding: '2px 8px' }}>
        <i className="fa-solid fa-link" style={{ fontSize: 9 }} />{label}
      </span>
    ) : (
      <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>跟随应用</span>
    );
  };

  const saveLimit = async () => {
    if (!limitModal) return;
    await api('POST', '/keys/limit', {
      id: limitModal.keyId,
      qpmLimit: limitForm.qpm.trim() === '' ? null : Number(limitForm.qpm),
      concurrencyLimit: limitForm.conc.trim() === '' ? null : Number(limitForm.conc),
      dailyTokenQuota: limitForm.daily.trim() === '' ? null : Number(limitForm.daily),
    });
    message.success('密钥限额已保存（未设项=不设限，仅受项目级约束）');
    setLimitModal(null);
    await load();
    onChanged();
  };
  const sugQpm = Math.max(1, Math.ceil((app.qpmLimit ?? 60) / (total + 1)));
  const sugDaily = app.monthlyTokenQuota && app.monthlyTokenQuota > 0
    ? Math.max(1000, Math.round(app.monthlyTokenQuota / 30 / (total + 1))) : null;

  return (
    <>
    <Drawer
      open={open}
      onClose={onClose}
      width={760}
      title={(
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <KeyOutlined style={{ color: 'var(--warning)' }} />
          <span>密钥工作台</span>
          <code className="mono" style={{ fontSize: 12, color: 'var(--text-muted)' }}>{app.appCode}</code>
        </div>
      )}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
          <Input
            allowClear
            prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)' }} />}
            placeholder="搜索密钥名称 / 归属人 / 掩码"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            style={{ width: 220 }}
          />
          <Segmented
            value={statusFilter === 'all' ? 'all' : String(statusFilter)}
            onChange={(v) => { setStatusFilter(v === 'all' ? 'all' : (Number(v) as 0 | 1)); setPage(1); }}
            options={[{ label: '全部', value: 'all' }, { label: '启用', value: '1' }, { label: '禁用', value: '0' }]}
          />
          <span style={{ marginLeft: 'auto' }} />
          <button className="btn-primary" onClick={() => onIssue(app)} style={{ fontSize: 12, padding: '6px 12px' }}>
            <PlusOutlined style={{ marginRight: 4 }} />签发密钥
          </button>
        </div>

        <div className="gw-card" style={{ overflow: 'hidden' }}>
          <table className="gw-table" style={{ width: '100%', fontSize: 12 }}>
            <thead>
              <tr>{['密钥名', '密钥（掩码）', '状态', '路由', '归属', '限额', '最近使用', '签发', '操作'].map((h, idx) => (
                <th key={h} style={{ textAlign: idx === 8 ? 'right' : 'left', padding: '8px 14px', fontWeight: 400 }}>{h}</th>
              ))}</tr>
            </thead>
            <tbody className="mono" style={{ opacity: loading ? 0.55 : 1 }}>
              {rows.map((k) => (
                <tr key={k.id}>
                  <td style={{ padding: '10px 14px' }}>{k.name}</td>
                  <td style={{ color: 'var(--text-secondary)' }}>{k.keyDisplay}</td>
                  <td>{k.status === 1 ? <span style={{ color: 'var(--success)' }}>启用</span> : <span style={{ color: 'var(--danger)' }}>禁用</span>}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    {k.routeAlias ? routeBadge(k) : (
                      <a onClick={() => onBind(k)} style={{ color: 'var(--brand)', fontSize: 11.5, fontWeight: 500, display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                        <i className="fa-solid fa-plus" style={{ fontSize: 10 }} />绑定路由
                      </a>
                    )}
                  </td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    {(k.ownerDisplay ?? k.owner)
                      ? <span style={{ color: 'var(--text-primary)' }}>{k.ownerDisplay ?? k.owner}</span>
                      : <a onClick={() => { setOwnerInput(''); setOwnerModal({ keyId: k.id, keyName: k.name });
                          fetchAllPages<{ id: number; username: string; name: string }>('/members/page').then(setMemberOptions).catch(() => setMemberOptions([])); }}
                          style={{ color: 'var(--brand)', fontSize: 11.5, fontWeight: 500, display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                          <i className="fa-solid fa-plus" style={{ fontSize: 10 }} />设置归属
                        </a>}
                  </td>
                  <td>
                    {limitText(k)
                      ? <a title="编辑限额" onClick={() => { setLimitForm({ qpm: k.qpmLimit ? String(k.qpmLimit) : '', conc: k.concurrencyLimit ? String(k.concurrencyLimit) : '', daily: k.dailyTokenQuota ? String(k.dailyTokenQuota) : '' }); setLimitModal({ keyId: k.id, keyName: k.name }); }}
                             className="badge" style={{ borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)', cursor: 'pointer', whiteSpace: 'nowrap' }}>{limitText(k)}</a>
                      : <a title="编辑限额" onClick={() => { setLimitForm({ qpm: '', conc: '', daily: '' }); setLimitModal({ keyId: k.id, keyName: k.name }); }}
                             style={{ color: 'var(--text-muted)', fontSize: 11 }}>不设限</a>}
                  </td>
                  <td style={{ color: 'var(--text-muted)' }}>{k.lastUsedAt ? String(k.lastUsedAt).slice(11, 19) : '—'}</td>
                  <td style={{ color: 'var(--text-muted)' }}>{k.createdAt ? String(k.createdAt).slice(0, 10) : '—'}</td>
                  <td style={{ textAlign: 'right', padding: '10px 14px', display: 'flex', gap: 12, justifyContent: 'flex-end' }}>
                    <a onClick={() => onBind(k)}>改绑</a>
                    <a onClick={() => toggleKey(k)} style={{ color: k.status === 1 ? 'var(--text-secondary)' : 'var(--success)' }}>{k.status === 1 ? '禁用' : '启用'}</a>
                    <a onClick={() => removeKey(k)} style={{ color: 'var(--text-secondary)' }}>删除</a>
                  </td>
                </tr>
              ))}
              {rows.length === 0 && (
                <tr><td colSpan={9} style={{ padding: '36px', textAlign: 'center', color: 'var(--text-muted)', fontSize: 12 }}>
                  {search || statusFilter !== 'all' ? '没有匹配的密钥——调整搜索或筛选条件' : '暂无密钥——点击右上角「签发密钥」签发第一个'}
                </td></tr>
              )}
            </tbody>
          </table>
          <Pager page={page} size={size} total={total} sizes={['10', '20', '50', '100']}
            onChange={(p, s) => { setPage(p); setSize(s); }} />
        </div>

        <div className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>
          <i className="fa-solid fa-shield-halved" style={{ color: 'var(--success)', marginRight: 6 }} />
          密钥明文仅签发时展示一次；禁用后 ≤1s 生效。以密钥代表个人身份时，归属人 = 签发人名/工号；轮换归属请签发新 Key 并禁用旧 Key（归属不可修改）。
        </div>
      </div>
    </Drawer>
    <Modal open={!!limitModal} title={`密钥限额 · ${limitModal?.keyName ?? ''}`} width={460}
      onCancel={() => setLimitModal(null)} onOk={saveLimit} okText="保存" cancelText="取消">
      <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <Field label="每分钟调用上限" en="qpm_limit" hint={`留空=不设限；建议 ${sugQpm}（项目 QPM ÷ 密钥数派生）`}>
          <Input value={limitForm.qpm} placeholder={String(sugQpm)} onChange={(e) => setLimitForm({ ...limitForm, qpm: e.target.value })} />
        </Field>
        <Field label="并发上限" en="concurrency_limit" hint="留空=不设限">
          <Input value={limitForm.conc} placeholder="如 2" onChange={(e) => setLimitForm({ ...limitForm, conc: e.target.value })} />
        </Field>
        <Field label="每日 token 上限" en="daily_token_quota" hint={sugDaily ? `留空=不设限；建议 ${sugDaily.toLocaleString()}（日月配额派生），越界 ≤1 分钟开始拒绝` : '留空=不设限，越界 ≤1 分钟开始拒绝'}>
          <Input value={limitForm.daily} placeholder={sugDaily ? String(sugDaily) : '如 500000'} onChange={(e) => setLimitForm({ ...limitForm, daily: e.target.value })} />
        </Field>
        <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>密钥限额与项目级限额同时生效，以更严者拒；数据面超限返回 429/403 并点名密钥。</div>
      </div>
    </Modal>

    {/* 设置归属弹窗（归属不可修改：仅空归属时可补录一次） */}
    <Modal open={!!ownerModal} title={<span>移交密钥 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{ownerModal?.keyName}</span></span>}
        onCancel={() => setOwnerModal(null)} onOk={saveOwner} okText="确认移交" cancelText="取消" width={420}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="归属成员" en="ownerMemberId" hint="移交后历史用量保留原归属">
          <Select style={{ width: '100%' }} placeholder="选择成员" value={ownerInput || undefined}
            onChange={(v: unknown) => setOwnerInput(String(v))}
            options={(memberOptions ?? []).map((m) => ({ value: String(m.id), label: `${m.name}（${m.username}）` }))} />
        </Field>
      </Modal>
    </>
  );
}

export interface AppLite {
  id: number;
  appCode: string;
  name: string;
  status: number;
  qpmLimit?: number;
  monthlyTokenQuota?: number;
}
