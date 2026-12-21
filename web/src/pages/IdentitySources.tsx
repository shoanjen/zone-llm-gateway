import { useEffect, useState } from 'react';
import { Modal, Input, InputNumber, App, Tag } from 'antd';
import {
  SettingOutlined, ApiOutlined, SyncOutlined, CopyOutlined,
} from '@ant-design/icons';
import Field from '../components/Field';
import Pager from '../components/Pager';
import api from '../api/client';

/**
 * 身份源（1:1 对齐 prototype/pages/identity-sources.html）：三家卡片（启用开关/凭据掩码/
 * 回跳复制/同步间隔/测试连接/立即同步）+ 同步历史表（五项计数）。平台管理员专属（菜单矩阵）。
 */
interface SourceRow {
  id?: number | null; type: string; enabled: boolean; configured: boolean;
  credentialMasked?: string | null; syncIntervalMinutes: number; lastSyncAt?: string | null;
}
interface RunRow {
  id: number; sourceType: string; triggerType: string; status: string;
  deptAdded: number; deptDisabled: number; memberAdded: number; memberUpdated: number;
  memberDisabled: number; keysDisabled: number; message?: string | null;
  startedAt?: string | null; finishedAt?: string | null;
}

const PROVIDERS: Array<{ type: string; label: string; sub: string; extraFields: string[] }> = [
  { type: 'FEISHU', label: '飞书', sub: 'FEISHU · 开放平台应用', extraFields: [] },
  { type: 'WECOM', label: '企业微信', sub: 'WECOM · 自建应用', extraFields: ['corpId', 'agentId'] },
  { type: 'DINGTALK', label: '钉钉', sub: 'DINGTALK · 企业内部应用', extraFields: ['corpId', 'agentId'] },
];
const FIELD_LABEL: Record<string, string> = {
  appKey: 'App Key / Corp ID', appSecret: 'App Secret', corpId: 'Corp ID', agentId: 'Agent ID',
};

function fmtTime(v?: string | null) {
  return v ? String(v).slice(0, 19).replace('T', ' ') : '—';
}
function elapsedSec(run: RunRow) {
  if (!run.startedAt || !run.finishedAt) return '—';
  const ms = new Date(run.finishedAt).getTime() - new Date(run.startedAt).getTime();
  return Number.isFinite(ms) && ms >= 0 ? `${(ms / 1000).toFixed(1)}s` : '—';
}

export default function IdentitySources() {
  const { message } = App.useApp();
  const [sources, setSources] = useState<SourceRow[]>([]);
  const [runs, setRuns] = useState<RunRow[]>([]);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [syncing, setSyncing] = useState<string | null>(null);
  const [cfgOpen, setCfgOpen] = useState<SourceRow | null>(null);
  const [form, setForm] = useState<Record<string, string>>({});
  const [interval, setIntervalMin] = useState<number>(0);
  const [skipTest, setSkipTest] = useState(false);
  const [origin] = useState(() => window.location.origin);

  const load = async () => {
    const [src, rn] = await Promise.all([
      api<SourceRow[]>('POST', '/identity-sources/page', {}),
      api<{ total: number; records: RunRow[] }>('POST', '/identity-sources/sync-runs/page', { page, size }),
    ]);
    setSources(src);
    setRuns(rn.records);
    setTotal(rn.total);
  };
  useEffect(() => { load(); }, [page, size]);

  const rowOf = (type: string) => sources.find((s) => s.type === type);

  const toggle = async (row: SourceRow) => {
    await api('POST', '/identity-sources/status', { type: row.type, enabled: !row.enabled });
    message.success(row.enabled ? '已停用（登录与同步即时失效）' : '已启用');
    load();
  };

  const test = async (row: SourceRow) => {
    const out = await api<{ ok: boolean; message?: string | null }>('POST', '/identity-sources/test', { type: row.type });
    out.ok ? message.success(`连通正常${out.message ? ` · ${out.message}` : ''}`)
      : message.error(`连通失败：${out.message ?? '未知原因'}`);
  };

  const sync = async (row: SourceRow) => {
    setSyncing(row.type);
    try {
      const res = await api<RunRow>('POST', '/identity-sources/sync', { type: row.type });
      if (res.status === 'OK') {
        message.success(`同步完成：部门 +${res.deptAdded}/-${res.deptDisabled} · 成员 +${res.memberAdded}/改${res.memberUpdated}/离职-${res.memberDisabled} · 密钥停用 ${res.keysDisabled}`);
      } else {
        message.warning(`同步失败：${res.message ?? '见同步历史'}`);
      }
      setRuns((prev) => [res, ...prev].slice(0, size));
      setTotal((t) => t + 1);
      load();
    } finally {
      setSyncing(null);
    }
  };

  const openCfg = (row: SourceRow) => {
    setForm({});
    setIntervalMin(row.syncIntervalMinutes ?? 0);
    setSkipTest(false);
    setCfgOpen(row);
  };

  const saveCfg = async () => {
    if (!cfgOpen) return;
    const credential: Record<string, string> = {};
    for (const key of ['appKey', 'appSecret', ...cfgOpenExtra(cfgOpen.type)]) {
      if (form[key]?.trim()) credential[key] = form[key].trim();
    }
    await api('POST', '/identity-sources/save', {
      type: cfgOpen.type,
      credential,
      redirectUri: `${origin}/login/callback`,
      syncIntervalMinutes: interval,
      enabled: rowOf(cfgOpen.type)?.enabled ?? true,
      skipTest,
    });
    message.success('已保存（凭据留空字段保持现值）');
    setCfgOpen(null);
    load();
  };

  const cfgOpenExtra = (type: string) => PROVIDERS.find((p) => p.type === type)?.extraFields ?? [];
  const copy = (text: string) => {
    navigator.clipboard?.writeText(text);
    message.success('已复制');
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
      {/* 三家卡片 */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 16 }}>
        {PROVIDERS.map((p) => {
          const row = rowOf(p.type);
          const configured = row?.configured ?? false;
          return (
            <div key={p.type} className="gw-card" style={{ padding: '18px 20px', display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <div style={{ width: 38, height: 38, borderRadius: 10, display: 'grid', placeItems: 'center', color: '#fff', fontSize: 16, background: 'linear-gradient(135deg, #4F46E5, #7C3AED)' }}>
                  <i className="fa-solid fa-id-card" />
                </div>
                <div style={{ flex: 1 }}>
                  <div style={{ fontWeight: 600, fontSize: 14 }}>{p.label}</div>
                  <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>{p.sub}</div>
                </div>
                <button
                  className={`switch${row?.enabled ? ' on' : ''}`}
                  title={row?.enabled ? '停用（登录与同步即时失效）' : '启用'}
                  onClick={() => row && toggle(row)}
                  style={{ width: 38, height: 22, borderRadius: 999, border: 'none', cursor: 'pointer', position: 'relative', background: row?.enabled ? 'var(--primary)' : '#CBD5E1', transition: '.18s', flex: 'none' }}
                >
                  <span style={{ position: 'absolute', top: 2, left: row?.enabled ? 18 : 2, width: 18, height: 18, borderRadius: '50%', background: '#fff', boxShadow: '0 1px 3px rgba(15,23,42,.25)', transition: '.18s' }} />
                </button>
              </div>
              <div style={{ fontSize: 12 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', padding: '7px 0', borderBottom: '1px dashed var(--border)' }}>
                  <span style={{ color: 'var(--text-muted)' }}>凭据</span>
                  <span className="mono" style={{ color: configured ? 'var(--text-secondary)' : 'var(--text-muted)', fontSize: 11 }}>
                    {configured ? (row?.credentialMasked ?? '—') : '未配置'}
                  </span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '7px 0', borderBottom: '1px dashed var(--border)' }}>
                  <span style={{ color: 'var(--text-muted)' }}>OAuth 回跳</span>
                  <span className="mono" style={{ fontSize: 11, color: 'var(--text-secondary)' }}>
                    {origin}/login/callback
                    <CopyOutlined style={{ marginLeft: 6, color: 'var(--primary)', cursor: 'pointer' }} onClick={() => copy(`${origin}/login/callback`)} />
                  </span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', padding: '7px 0', borderBottom: '1px dashed var(--border)' }}>
                  <span style={{ color: 'var(--text-muted)' }}>自动同步</span>
                  <span style={{ color: 'var(--text-secondary)' }}>
                    {row?.syncIntervalMinutes ? `每 ${row.syncIntervalMinutes} 分钟` : '不自动（手动）'}
                  </span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', padding: '7px 0' }}>
                  <span style={{ color: 'var(--text-muted)' }}>最近同步</span>
                  <span className="mono" style={{ fontSize: 11, color: 'var(--text-secondary)' }}>
                    {row?.lastSyncAt ? fmtTime(row.lastSyncAt) : '从未同步'}
                  </span>
                </div>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button className="btn-primary" style={{ flex: 1, justifyContent: 'center', padding: '6px 10px', fontSize: 12 }} onClick={() => openCfg(row ?? { type: p.type, enabled: false, configured: false, syncIntervalMinutes: 0 })}>
                  <SettingOutlined style={{ marginRight: 4 }} />{configured ? '配置' : '去配置'}
                </button>
                <button className="btn-ghost" disabled={!configured} style={{ flex: 1, justifyContent: 'center', padding: '6px 10px', fontSize: 12, opacity: configured ? 1 : .5, cursor: configured ? 'pointer' : 'not-allowed' }} onClick={() => row && test(row)}>
                  <ApiOutlined style={{ marginRight: 4 }} />测试连接
                </button>
                <button className="btn-ghost" disabled={!configured || syncing === p.type} style={{ flex: 1, justifyContent: 'center', padding: '6px 10px', fontSize: 12, opacity: configured ? 1 : .5, cursor: configured ? 'pointer' : 'not-allowed' }} onClick={() => row && sync(row)}>
                  <SyncOutlined spin={syncing === p.type} style={{ marginRight: 4 }} />立即同步
                </button>
              </div>
            </div>
          );
        })}
      </div>

      {/* 同步历史 */}
      <div className="gw-card" style={{ overflowX: 'auto' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '14px 16px' }}>
          <span style={{ fontWeight: 500 }}>同步历史</span>
          <Tag style={{ marginInlineEnd: 0, fontSize: 11 }}>自动同步由调度触发 · 报告留档可审计</Tag>
        </div>
        <table style={{ minWidth: 860 }}>
          <thead>
            <tr>
              {['时间', '来源', '触发', '状态', '部门 +/−', '成员 +', '成员改', '离职 −', '密钥停 −', '耗时'].map((h) => (
                <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {runs.map((r) => (
              <tr key={r.id}>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{fmtTime(r.finishedAt ?? r.startedAt)}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{PROVIDERS.find((p) => p.type === r.sourceType)?.label ?? r.sourceType}</td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                  <Tag color={r.triggerType === 'MANUAL' ? 'purple' : 'cyan'} style={{ marginInlineEnd: 0, fontSize: 10.5 }}>{r.triggerType === 'MANUAL' ? '手动' : '周期'}</Tag>
                </td>
                <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>
                  <span style={{ color: r.status === 'OK' ? 'var(--success, #059669)' : 'var(--danger, #E11D48)' }}>{r.status}</span>
                  {r.status !== 'OK' && r.message && (
                    <div style={{ fontSize: 11, color: 'var(--danger, #E11D48)', maxWidth: 260, whiteSpace: 'normal' }}>{r.message}</div>
                  )}
                </td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5 }}>
                  <span style={{ color: r.deptAdded ? 'var(--success, #059669)' : 'var(--text-muted)' }}>+{r.deptAdded}</span>
                  {' / '}
                  <span style={{ color: r.deptDisabled ? 'var(--danger, #E11D48)' : 'var(--text-muted)' }}>−{r.deptDisabled}</span>
                </td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5, color: r.memberAdded ? 'var(--success, #059669)' : 'var(--text-muted)' }}>+{r.memberAdded}</td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5, color: r.memberUpdated ? 'var(--text-secondary)' : 'var(--text-muted)' }}>{r.memberUpdated}</td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5, color: r.memberDisabled ? 'var(--danger, #E11D48)' : 'var(--text-muted)' }}>−{r.memberDisabled}</td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5, color: r.keysDisabled ? 'var(--danger, #E11D48)' : 'var(--text-muted)' }}>−{r.keysDisabled}</td>
                <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11.5 }}>{elapsedSec(r)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      {/* 配置弹窗（三家同构；企微/钉钉多 Corp ID/Agent ID） */}
      <Modal open={!!cfgOpen} title={`配置 · ${cfgOpen?.type ?? ''}`} onCancel={() => setCfgOpen(null)} onOk={saveCfg} okText="保存" cancelText="取消" width={480}
        okButtonProps={{ className: 'btn-primary' }}>
        {cfgOpen && (
          <>
            <Field label={FIELD_LABEL.appKey} en="appKey">
              <Input className="mono" value={form.appKey ?? ''} onChange={(e) => setForm({ ...form, appKey: e.target.value })} placeholder={cfgOpen.configured ? '留空 = 保持现值' : 'cli_xxx / ww_xxx'} />
            </Field>
            <Field label={FIELD_LABEL.appSecret} en="appSecret" hint="AES-GCM 加密落库；留空 = 保持现值（掩码已配置）">
              <Input.Password className="mono" value={form.appSecret ?? ''} onChange={(e) => setForm({ ...form, appSecret: e.target.value })} placeholder={cfgOpen.configured ? '留空 = 保持现值' : '必填'} />
            </Field>
            {cfgOpenExtra(cfgOpen.type).map((key) => (
              <Field key={key} label={FIELD_LABEL[key]} en={key}>
                <Input className="mono" value={form[key] ?? ''} onChange={(e) => setForm({ ...form, [key]: e.target.value })} placeholder={key === 'agentId' ? '1000002' : key === 'corpId' ? 'ww1234…' : ''} />
              </Field>
            ))}
            <Field label="自动同步间隔（分钟）" en="syncIntervalMinutes" hint="0 = 不自动，仅手动触发">
              <InputNumber style={{ width: '100%' }} min={0} value={interval} onChange={(v) => setIntervalMin(v ?? 0)} />
            </Field>
            <Field label="OAuth 回跳地址" en="redirect_uri">
              <Input className="mono" value={`${origin}/login/callback`} disabled />
            </Field>
            <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--text-secondary)' }}>
              <input type="checkbox" checked={skipTest} onChange={(e) => setSkipTest(e.target.checked)} />
              保存时跳过连通性测试（无外网环境）
            </label>
          </>
        )}
      </Modal>
    </div>
  );
}
