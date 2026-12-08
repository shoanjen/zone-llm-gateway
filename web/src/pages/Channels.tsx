import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Modal, Input, InputNumber, Select, App, Popover, Checkbox } from 'antd';
import { StatusDot, type DotState } from '../components/Icons';
import Field, { cnEn } from '../components/Field';
import Pager from '../components/Pager';
import ModelsDrawer from '../components/ModelsDrawer';
import { FALLBACK_PROVIDERS, metaOf, type ProviderRecord } from '../providers';
import api from '../api/client';

interface Channel {
  id: number; code: string; name: string; provider: string; baseUrl?: string;
  timeoutMs: number; credentialMode: string; credentialRef?: string; credentialMasked: string;
  status: number; extra?: string; modelCount?: number;
}

/** 渠道表可显隐列（状态/操作固定） */
type ColumnKey = 'name' | 'code' | 'provider' | 'baseUrl' | 'credential' | 'models';
const COLUMN_DEFS: Array<{ key: ColumnKey; label: string }> = [
  { key: 'name', label: '名称' },
  { key: 'code', label: '编码' },
  { key: 'provider', label: '厂商' },
  { key: 'baseUrl', label: '接口地址' },
  { key: 'credential', label: '凭据' },
  { key: 'models', label: '模型' },
];
const COLUMN_CODES: readonly string[] = COLUMN_DEFS.map((d) => d.key);

/** 凭据模式（value=后端枚举，label/hint 带中文含义） */
const CREDENTIAL_MODES = [
  { value: 'ENV_REF', cn: '环境变量引用', hint: '网关进程从环境变量读取' },
  { value: 'ENCRYPTED', cn: '加密存储', hint: 'AES-GCM 加密入库，仅录入一次' },
  { value: 'NONE', cn: '不使用凭据', hint: '该渠道无需鉴权' },
] as const;

const stateText: Record<string, string> = { online: '在线', blacklisted: '拉黑', disabled: '禁用', unconfigured: '待配置' };
const toState = (s: string): DotState => (s === 'online' ? 'online' : s === 'blacklisted' ? 'blacklist' : s === 'unconfigured' ? 'unconfigured' : 'disabled');
const stateColor = (s: string) =>
  s === 'online' ? 'var(--success)' : s === 'blacklisted' ? 'var(--danger)' : s === 'unconfigured' ? 'var(--warning)' : 'var(--text-muted)';

/** 渠道与模型（FR-05/06/25）：表格列表 + 模型工作台抽屉（后端分页）+ 列显隐自定义，ENCRYPTED 明文仅录入不回读 */
export default function Channels() {
  const [channels, setChannels] = useState<Channel[]>([]);
  // 厂商下拉数据源：优先管理面 API（厂商管理页维护），失败退化为内置 fallback
  const [providers, setProviders] = useState<ProviderRecord[]>(FALLBACK_PROVIDERS);
  const [createOpen, setCreateOpen] = useState(false);
  const [editChannel, setEditChannel] = useState<Channel | null>(null);
  const [modelsFor, setModelsFor] = useState<Channel | null>(null);
  const emptyForm = { code: '', name: '', provider: 'zhipu', baseUrl: '', timeoutMs: '120000', credentialMode: 'ENV_REF', credentialRef: '', credentialPlain: '', extra: '' };
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  // 列显隐自定义：localStorage 记住；脏数据（非 JSON/未知列 code）回退全显
  const [hiddenCols, setHiddenCols] = useState<string[]>(() => {
    try {
      const saved = JSON.parse(localStorage.getItem('gw.channels.columns') ?? '[]');
      return Array.isArray(saved) ? saved.filter((c: string) => COLUMN_CODES.includes(c)) : [];
    } catch { return []; }
  });
  const toggleCol = (key: ColumnKey) => setHiddenCols((p) => {
    const next = p.includes(key) ? p.filter((x) => x !== key) : [...p, key];
    localStorage.setItem('gw.channels.columns', JSON.stringify(next));
    return next;
  });
  // 新建表单按默认厂商预填充 base_url/凭据引用（厂商记录已有默认值，无需手填）
  const freshCreateForm = () => {
    const def = providers.find((p) => p.code === emptyForm.provider);
    return { ...emptyForm, baseUrl: def?.baseUrl ?? '', credentialRef: def?.envKey ?? '' };
  };
  const [form, setForm] = useState(emptyForm);
  const [errors, setErrors] = useState<Record<string, string>>({});
  // 表单任意变更即清除错误提示（下次提交时重新校验）
  const setFormClean = (f: typeof emptyForm) => { setForm(f); if (Object.keys(errors).length) setErrors({}); };
  const kw = search;
  const visible = channels;
  const { pathname } = useLocation();
  // 静态 message/Modal.confirm 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message, modal } = App.useApp();
  // 路由切换时自动关闭弹窗
  useEffect(() => { setCreateOpen(false); setEditChannel(null); setModelsFor(null); setErrors({}); }, [pathname]);

  // 关键字 debounce 300ms → 后端检索并回第一页
  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    const out = await api<{ total: number; records: Channel[] }>('POST', '/channels/page', { page, size, keyword: search || undefined });
    setChannels(out.records);
    setTotal(out.total);
  };
  const loadProviders = async () => {
    try {
      const out = await api<{ total: number; records: ProviderRecord[] }>('POST', '/providers/page', { page: 1, size: 500 });
      if (out.records.length) setProviders(out.records);
    } catch { /* 接口失败保留 fallback 清单 */ }
  };
  useEffect(() => { load(); loadProviders(); }, [page, size, search]);

  const probe = async (id: number) => {
    try {
      // 单渠道探测复用批量端点（POST /channels/probe + ids；结果以 message 通知，不占表格行）
      const rs = await api<Array<{ channelId: number; online: boolean; latencyMs?: number; reason?: string }>>(
        'POST', '/channels/probe', { ids: [id] });
      const r = rs.find((x) => x.channelId === id);
      if (!r) { message.warning('无探测结果'); return; }
      if (r.online) message.success(`在线 ${r.latencyMs}ms`);
      else message.warning(`离线 ${r.reason ?? ''}`);
    } catch (e) {
      message.error(`探测失败 ${e instanceof Error ? e.message : ''}`);
    }
  };

  const probeAll = async () => {
    const rs = await api<Array<{ channelId: number; online: boolean; latencyMs?: number }>>('POST', '/channels/probe', {});
    message.success(`探测完成：在线 ${rs.filter((r) => r.online).length}/${rs.length}`);
    load();
  };

  const clone = async (c: Channel) => {
    await api('POST', '/channels/clone', { id: c.id });
    message.success('已克隆（新渠道默认停用，请重填凭据后启用）');
    load();
  };

  const toggle = async (c: Channel) => {
    await api('POST', '/channels/update', { id: c.id, status: c.status === 1 ? 0 : 1 });
    message.success(c.status === 1 ? '渠道已停用（路由自动跳过）' : '渠道已启用');
    load();
  };

  const remove = (c: Channel) => {
    modal.confirm({
      title: `删除渠道 ${c.code}？`,
      content: '将同时删除该渠道下全部模型；引用它的路由候选将自动失效。',
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => { await api('POST', '/channels/delete', { id: c.id }); message.success('已删除'); load(); },
    });
  };

  const openEdit = (c: Channel) => {
    setEditChannel(c);
    setErrors({});
    const def = providers.find((p) => p.code === c.provider);
    setForm({
      code: c.code, name: c.name, provider: c.provider,
      // 留空字段回填厂商默认值（ENV_REF）；已存值不动
      baseUrl: c.baseUrl || def?.baseUrl || '',
      timeoutMs: String(c.timeoutMs), credentialMode: c.credentialMode,
      credentialRef: c.credentialRef || (c.credentialMode === 'NONE' ? '' : def?.envKey || ''),
      credentialPlain: '', extra: c.extra ?? '',
    });
  };

  /** 弹窗表单校验：必填红框 + 字段下方错误文案（isCreate=false 时编码只读不校验、明文可不填=保留旧值） */
  const validateChannel = (isCreate: boolean) => {
    const e: Record<string, string> = {};
    if (isCreate && !form.code.trim()) e.code = '请输入渠道编码';
    if (!form.name.trim()) e.name = '请输入名称';
    if (isCreate && form.credentialMode === 'ENCRYPTED' && !form.credentialPlain.trim()) e.credentialPlain = 'ENCRYPTED 渠道必须提供凭据明文';
    if (form.extra.trim()) { try { JSON.parse(form.extra); } catch { e.extra = '不是合法的 JSON'; } }
    setErrors(e);
    return Object.keys(e).length === 0;
  };

  const submitCreate = async () => {
    if (!validateChannel(true)) return;
    await api('POST', '/channels/create', {
      code: form.code, name: form.name, provider: form.provider, baseUrl: form.baseUrl || null,
      timeoutMs: +form.timeoutMs, credentialMode: form.credentialMode, credentialRef: form.credentialRef || null,
      credentialPlain: form.credentialMode === 'ENCRYPTED' ? form.credentialPlain : undefined,
      extra: form.extra || null, status: 1,
    });
    setCreateOpen(false); setForm(emptyForm); setErrors({});
    message.success('渠道已创建');
    load();
  };

  const submitEdit = async () => {
    if (!editChannel) return;
    if (!validateChannel(false)) return;
    await api('POST', '/channels/update', {
      id: editChannel.id,
      name: form.name, baseUrl: form.baseUrl || null, timeoutMs: +form.timeoutMs,
      credentialMode: form.credentialMode, credentialRef: form.credentialRef || null,
      credentialPlain: form.credentialMode === 'ENCRYPTED' && form.credentialPlain ? form.credentialPlain : undefined,
      extra: form.extra || null,
    });
    setEditChannel(null); setErrors({});
    message.success('渠道已更新');
    load();
  };

  const colVisible = (key: ColumnKey) => !hiddenCols.includes(key);
  const shownCols = COLUMN_DEFS.filter((d) => colVisible(d.key));

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16, alignItems: 'stretch' }}>
      <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
        <Input allowClear
          prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)', marginRight: 2 }} />}
          placeholder="搜索 编码 / 名称 / 厂商 / 地址 / 模型名"
          value={keyword} onChange={(e) => setKeyword(e.target.value)}
          style={{ maxWidth: 380 }} />
        <Popover
          trigger="click"
          title={<span style={{ fontSize: 12 }}>显示列<span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginLeft: 6 }}>状态 / 操作固定</span></span>}
          content={(
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              {COLUMN_DEFS.map((d) => (
                <label key={d.key} style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, cursor: 'pointer' }}>
                  <Checkbox checked={colVisible(d.key)} onChange={() => toggleCol(d.key)} />{d.label}
                </label>
              ))}
            </div>
          )}>
          <button className="btn-ghost" style={ghostBtn}><i className="fa-solid fa-table-columns" style={{ marginRight: 6 }} />列设置</button>
        </Popover>
        <span style={{ marginLeft: 'auto' }} />
        <button className="btn-ghost" onClick={probeAll} style={ghostBtn}><i className="fa-solid fa-heart-pulse" style={{ marginRight: 6 }} />批量探测</button>
        <button className="btn-primary" onClick={() => { setForm(freshCreateForm()); setErrors({}); setCreateOpen(true); }} style={primaryBtn}><i className="fa-solid fa-plus" style={{ marginRight: 6 }} />新建渠道</button>
      </div>

      <div className="gw-card" style={{ overflow: 'hidden' }}>
        <div style={{ overflowX: 'auto' }}>
        <table className="gw-table" style={{ width: '100%', minWidth: 980, fontSize: 12 }}>
          <thead>
            <tr>
              <th style={{ textAlign: 'left', padding: '8px 12px', fontWeight: 400, whiteSpace: 'nowrap' }}>状态</th>
              {shownCols.map((d) => (
                <th key={d.key} style={{ textAlign: 'left', padding: '8px 12px', fontWeight: 400, whiteSpace: 'nowrap' }}>{d.label}</th>
              ))}
              <th style={{ textAlign: 'right', padding: '8px 12px', fontWeight: 400, whiteSpace: 'nowrap' }}>操作</th>
            </tr>
          </thead>
          <tbody className="mono">
            {visible.map((c, i) => {
              const st = c.status === 1 ? 'online' : c.status === 2 ? 'unconfigured' : 'disabled';
              return (
                <tr key={c.id} className="fade-up" style={{ animationDelay: `${i * 40}ms` }}>
                  <td style={{ padding: '10px 12px', whiteSpace: 'nowrap' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <StatusDot state={toState(st)} />
                      <span className="badge" style={{ borderColor: `${stateColor(st)}66`, color: stateColor(st) }}>{stateText[st]}</span>
                    </div>
                  </td>
                  {colVisible('name') && <td className="mono" style={{ padding: '10px 12px', fontWeight: 500, whiteSpace: 'nowrap', maxWidth: 140, overflow: 'hidden', textOverflow: 'ellipsis' }} title={c.name}>{c.name}</td>}
                  {colVisible('code') && <td style={{ padding: '10px 12px' }}><code className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 4, padding: '2px 6px', whiteSpace: 'nowrap' }}>{c.code}</code></td>}
                  {colVisible('provider') && <td style={{ padding: '10px 12px', whiteSpace: 'nowrap' }}><span className="badge" style={{ borderColor: 'var(--border-strong)', color: 'var(--text-secondary)' }}>{c.provider}</span></td>}
                  {colVisible('baseUrl') && <td className="mono" style={{ padding: '10px 12px', color: 'var(--text-secondary)', maxWidth: 150, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{c.baseUrl || '进程内 · 不发起网络调用'}</td>}
                  {colVisible('credential') && <td className="mono" style={{ padding: '10px 12px', color: 'var(--text-secondary)', whiteSpace: 'nowrap', maxWidth: 150, overflow: 'hidden', textOverflow: 'ellipsis' }} title={c.credentialMasked}><i className="fa-solid fa-key" style={{ color: 'var(--warning)', marginRight: 6 }} />{c.credentialMasked}</td>}
                  {colVisible('models') && (
                    <td style={{ padding: '10px 12px' }}>
                      <a onClick={() => setModelsFor(c)} style={{ color: 'var(--brand)', fontSize: 12, fontWeight: 500, display: 'inline-flex', alignItems: 'center', gap: 4, whiteSpace: 'nowrap' }}>
                        {c.modelCount ?? 0} <i className="fa-solid fa-angle-right" style={{ fontSize: 9 }} />
                      </a>
                    </td>
                  )}
                  <td style={{ textAlign: 'right', padding: '10px 12px', whiteSpace: 'nowrap' }}>
                    <span style={{ display: 'inline-flex', gap: 4, alignItems: 'center' }}>
                      <button className="btn-ghost" onClick={() => probe(c.id)} style={miniBtn} title="探测"><i className="fa-solid fa-heart-pulse" /></button>
                      <button className="btn-ghost" onClick={() => clone(c)} style={miniBtn} title="克隆"><i className="fa-regular fa-clone" /></button>
                      <button className="btn-ghost" onClick={() => openEdit(c)} style={miniBtn} title="编辑"><i className="fa-solid fa-pen" /></button>
                      <button className="btn-ghost" onClick={() => toggle(c)} style={miniBtn} title="启停"><i className="fa-solid fa-power-off" /></button>
                      <button className="btn-danger" onClick={() => remove(c)} style={miniBtn} title="删除"><i className="fa-solid fa-trash" /></button>
                    </span>
                  </td>
                </tr>
              );
            })}
            {visible.length === 0 && (
              <tr><td colSpan={2 + shownCols.length} style={{ padding: '36px', textAlign: 'center', color: 'var(--text-muted)', fontSize: 12 }}>
                {kw ? `关键字「${kw}」没有命中任何渠道或模型` : '新建渠道并接入上游模型后在此展示'}
              </td></tr>
            )}
          </tbody>
        </table>
        </div>
        <Pager page={page} size={size} total={total} sizes={['10', '20', '50', '100']} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      {/* 模型工作台抽屉：按需加载（模型列表不再随页面逐渠道拉取） */}
      <ModelsDrawer channel={modelsFor ? { id: modelsFor.id, code: modelsFor.code, name: modelsFor.name } : null}
        open={!!modelsFor} onClose={() => setModelsFor(null)} onChanged={load} />

      {/* 新建渠道 */}
      <Modal open={createOpen} title="新建渠道" onCancel={() => setCreateOpen(false)} onOk={submitCreate} okText="创建" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ChannelForm form={form} setForm={setFormClean} errors={errors} providers={providers} />
      </Modal>

      {/* 编辑渠道 */}
      <Modal open={!!editChannel} title={`编辑渠道 · ${editChannel?.code ?? ''}`} onCancel={() => setEditChannel(null)} onOk={submitEdit} okText="保存" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ChannelForm form={form} setForm={setFormClean} editing errors={errors} providers={providers} />
      </Modal>
    </div>
  );
}

/** 渠道表单（新建/编辑共用；编辑时 code 只读）。占位随所选厂商记录联动（API 数据源，fallback 见 providers.ts） */
function ChannelForm({ form, setForm, editing, errors, providers }: {
  form: { code: string; name: string; provider: string; baseUrl: string; timeoutMs: string; credentialMode: string; credentialRef: string; credentialPlain: string; extra: string };
  setForm: (f: any) => void; editing?: boolean; errors?: Record<string, string>;
  providers: ProviderRecord[];
}) {
  // 下拉仅展示启用厂商（spec：停用项不展示）
  const options = providers.filter((p) => p.status === 1);
  const selected = options.find((p) => p.code === form.provider) ?? providers.find((p) => p.code === form.provider);
  const isMock = selected?.adapter === 'mock';
  const meta = metaOf(selected, form.provider);
  const err = (k: string) => errors?.[k];
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="渠道编码" en="code" required={!editing} error={err('code')} hint={editing ? '编码创建后不可修改' : '全局唯一，小写英文/数字/短横线'}>
          <Input value={form.code} disabled={editing} onChange={(e) => setForm({ ...form, code: e.target.value })} placeholder="openai-01" className="mono" status={err('code') ? 'error' : undefined} />
        </Field>
        <Field label="名称" en="name" required error={err('name')}>
          <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="如 智谱 GLM 主渠道" status={err('name') ? 'error' : undefined} />
        </Field>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="上游厂商" en="provider">
          <Select style={{ width: '100%' }} popupMatchSelectWidth={false} value={form.provider}
            onChange={(v) => {
              const prev = options.find((x) => x.code === form.provider);
              const next = options.find((x) => x.code === v);
              const mock = next?.adapter === 'mock';
              const mode = mock && form.credentialMode !== 'NONE' ? 'NONE' : form.credentialMode;
              // 智能填充：字段为空或等于上一厂商默认值 → 随新厂商刷新；手动改写保留
              const pick = (cur: string, prevDef?: string | null, nextDef?: string | null) =>
                !cur || cur === (prevDef ?? '') ? (nextDef ?? '') : cur;
              setForm({
                ...form,
                provider: v,
                credentialMode: mode,
                baseUrl: mode === 'NONE' ? form.baseUrl : pick(form.baseUrl, prev?.baseUrl, next?.baseUrl),
                credentialRef: mode === 'NONE' ? form.credentialRef : pick(form.credentialRef, prev?.envKey, next?.envKey),
              });
            }}
            options={options.map((p) => ({ value: p.code, label: cnEn(p.displayName, p.code) }))} />
        </Field>
        <Field label="超时" en="timeout">
          <InputNumber style={{ width: '100%' }} min={5000} step={5000} addonAfter="ms" value={+form.timeoutMs || 120000} onChange={(v) => setForm({ ...form, timeoutMs: String(v ?? 120000) })} className="mono" />
        </Field>
      </div>
      <Field label="接口地址" en="base_url" hint={isMock ? 'mock 渠道走进程内 Mock 上游，留空即可' : '已带出厂商默认地址，可按需修改（不同渠道可指向不同网关/代理）'}>
        <Input value={form.baseUrl} onChange={(e) => setForm({ ...form, baseUrl: e.target.value })} placeholder={isMock ? 'mock 渠道无需填写' : meta.baseUrl} className="mono" />
      </Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="凭据模式" en="credential_mode" hint={CREDENTIAL_MODES.find((m) => m.value === form.credentialMode)?.hint}>
          <Select style={{ width: '100%' }} value={form.credentialMode} onChange={(v) => setForm({ ...form, credentialMode: v })}
            options={CREDENTIAL_MODES.map((m) => ({ value: m.value, label: cnEn(m.cn, m.value) }))} />
        </Field>
        <Field label="凭据引用" en="credential_ref" hint={form.credentialMode === 'ENV_REF'
          ? (selected?.envKey ? `密钥已存于根 .env 的 ${selected.envKey}（厂商管理写入/维护），此处无需填写明文` : '环境变量名（网关进程读取；密钥可在厂商管理中录入，自动写入根 .env）')
          : form.credentialMode === 'ENCRYPTED' ? 'AES-GCM 加密入库' : '不使用凭据'}>
          <Input value={form.credentialRef} onChange={(e) => setForm({ ...form, credentialRef: e.target.value })}
            placeholder={isMock ? 'mock 渠道无需凭据' : meta.envKey} className="mono" disabled={form.credentialMode !== 'ENV_REF'} />
        </Field>
      </div>
      {form.credentialMode === 'ENCRYPTED' && (
        <Field label="凭据明文" en="credential_plain" hint="仅录入一次，AES-GCM 加密入库，永不回读" error={err('credentialPlain')}>
          <Input.Password value={form.credentialPlain} onChange={(e) => setForm({ ...form, credentialPlain: e.target.value })}
            placeholder="粘贴厂商 API Key 明文" className="mono" status={err('credentialPlain') ? 'error' : undefined} />
        </Field>
      )}
      <Field label="扩展配置" en="extra" hint="JSON 格式；mock 渠道可配 chunkIntervalMs / totalTokens / failRate，留空 = 无自定义配置" error={err('extra')}>
        <Input.TextArea value={form.extra} onChange={(e) => setForm({ ...form, extra: e.target.value })}
          placeholder='{"chunkIntervalMs":80,"totalTokens":60,"failRate":0}' className="mono" rows={3}
          status={err('extra') ? 'error' : undefined} />
      </Field>
    </div>
  );
}

const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '8px 14px' };
const ghostBtn: React.CSSProperties = { fontSize: 12, padding: '8px 14px' };
const miniBtn: React.CSSProperties = { ...primaryBtn, fontSize: 11, padding: '4px 7px' };
const okBtn: React.CSSProperties = {};
