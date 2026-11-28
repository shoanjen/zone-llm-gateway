import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Modal, Input, InputNumber, Select, App } from 'antd';
import { StatusDot, type DotState } from '../components/Icons';
import Field, { cnEn } from '../components/Field';
import Pager from '../components/Pager';
import { FALLBACK_PROVIDERS, metaOf, type ProviderRecord } from '../providers';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

interface Channel {
  id: number; code: string; name: string; provider: string; baseUrl?: string;
  timeoutMs: number; credentialMode: string; credentialRef?: string; credentialMasked: string;
  status: number; extra?: string;
}
interface Model { id: number; channelId: number; modelName: string; capability: string; contextLength?: number; priceIn: number; priceOut: number; status: number; }

const stateText: Record<string, string> = { online: '在线', blacklisted: '拉黑', disabled: '禁用', unconfigured: '待配置' };
const toState = (s: string): DotState => (s === 'online' ? 'online' : s === 'blacklisted' ? 'blacklist' : s === 'unconfigured' ? 'unconfigured' : 'disabled');
const stateColor = (s: string) =>
  s === 'online' ? 'var(--success)' : s === 'blacklisted' ? 'var(--danger)' : s === 'unconfigured' ? 'var(--warning)' : 'var(--text-muted)';

/** 凭据模式（value=后端枚举，label/hint 带中文含义） */
const CREDENTIAL_MODES = [
  { value: 'ENV_REF', cn: '环境变量引用', hint: '网关进程从环境变量读取' },
  { value: 'ENCRYPTED', cn: '加密存储', hint: 'AES-GCM 加密入库，仅录入一次' },
  { value: 'NONE', cn: '不使用凭据', hint: '该渠道无需鉴权' },
] as const;

/** 模型能力 */
const CAPABILITIES = [
  { value: 'chat', cn: '对话' },
  { value: 'vision', cn: '视觉' },
  { value: 'embedding', cn: '向量嵌入' },
] as const;

/** 渠道与模型（FR-05/06/25）：新建/编辑/克隆/启停/探测/批量探测/模型编辑，ENCRYPTED 明文仅录入不回读 */
export default function Channels() {
  const [channels, setChannels] = useState<Channel[]>([]);
  const [models, setModels] = useState<Record<number, Model[]>>({});
  // 厂商下拉数据源：优先管理面 API（厂商管理页维护），失败退化为内置 fallback
  const [providers, setProviders] = useState<ProviderRecord[]>(FALLBACK_PROVIDERS);
  const [createOpen, setCreateOpen] = useState(false);
  const [editChannel, setEditChannel] = useState<Channel | null>(null);
  const [editingModel, setEditingModel] = useState<Model | null>(null);
  const [createModelFor, setCreateModelFor] = useState<Channel | null>(null);
  const [modelErrors, setModelErrors] = useState<Record<string, string>>({});
  const [probeResults, setProbeResults] = useState<Record<number, string>>({});
  const emptyForm = { code: '', name: '', provider: 'zhipu', baseUrl: '', timeoutMs: '120000', credentialMode: 'ENV_REF', credentialRef: '', credentialPlain: '', extra: '' };
  // 渠道卡片折叠状态（默认折叠，仅头部常显）；标准分页 + 后端 keyword（含模型名匹配）
  const [expanded, setExpanded] = useState<Record<number, boolean>>({});
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(8);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  // 新建表单按默认厂商预填充 base_url/凭据引用（厂商记录已有默认值，无需手填）
  const freshCreateForm = () => {
    const def = providers.find((p) => p.code === emptyForm.provider);
    return { ...emptyForm, baseUrl: def?.baseUrl ?? '', credentialRef: def?.envKey ?? '' };
  };
  const [form, setForm] = useState(emptyForm);
  const [errors, setErrors] = useState<Record<string, string>>({});
  // 表单任意变更即清除错误提示（下次提交时重新校验）
  const setFormClean = (f: typeof emptyForm) => { setForm(f); if (Object.keys(errors).length) setErrors({}); };
  const [modelForm, setModelForm] = useState({ modelName: '', capability: 'chat', contextLength: '0', priceIn: '0', priceOut: '0', status: 1 });
  const kw = search;
  const visible = channels;
  const allExpanded = visible.length > 0 && visible.every((c) => expanded[c.id]);
  const toggleAll = () => {
    const next: Record<number, boolean> = {};
    if (!allExpanded) visible.forEach((c) => { next[c.id] = true; });
    setExpanded(next);
  };
  const { pathname } = useLocation();
  // 静态 message/Modal.confirm 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message, modal } = App.useApp();
  // 路由切换时自动关闭弹窗
  useEffect(() => { setCreateOpen(false); setEditChannel(null); setEditingModel(null); setCreateModelFor(null); setModelErrors({}); }, [pathname]);

  // 关键字 debounce 300ms → 后端检索并回第一页
  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    const out = await api<{ total: number; records: Channel[] }>('POST', '/channels/page', { page, size, keyword: search || undefined });
    setChannels(out.records);
    setTotal(out.total);
    for (const c of out.records) {
      const m = await api<Model[]>('GET', `/channels/${c.id}/models`);
      setModels((prev) => ({ ...prev, [c.id]: m }));
    }
  };
  const loadProviders = async () => {
    try {
      const out = await api<{ total: number; records: ProviderRecord[] }>('POST', '/providers/page', { page: 1, size: 500 });
      if (out.records.length) setProviders(out.records);
    } catch { /* 接口失败保留 fallback 清单 */ }
  };
  useEffect(() => { load(); loadProviders(); }, [page, size, search]);

  const probe = async (id: number) => {
    setProbeResults((p) => ({ ...p, [id]: '探测中…' }));
    try {
      const r = await api<{ online: boolean; latencyMs?: number; reason?: string }>('POST', `/channels/${id}/probe`);
      setProbeResults((p) => ({ ...p, [id]: r.online ? `在线 ${r.latencyMs}ms` : `离线 ${r.reason ?? ''}` }));
    } catch (e) {
      setProbeResults((p) => ({ ...p, [id]: `失败 ${e instanceof Error ? e.message : ''}` }));
    }
    setTimeout(() => setProbeResults((p) => ({ ...p, [id]: '' })), 2500);
  };

  const probeAll = async () => {
    const rs = await api<Array<{ channelId: number; online: boolean; latencyMs?: number }>>('POST', '/channels/probe', {});
    setProbeResults(Object.fromEntries(rs.map((r) => [r.channelId, r.online ? `在线 ${r.latencyMs}ms` : '离线'])));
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

  // 模型表单任意变更即清除错误提示
  const setModelFormClean = (f: typeof modelForm) => { setModelForm(f); if (Object.keys(modelErrors).length) setModelErrors({}); };

  const saveModelEdit = async () => {
    if (!editingModel) return;
    if (!modelForm.modelName.trim()) { setModelErrors({ modelName: '请输入上游模型名' }); return; }
    await api('POST', '/models/update', {
      id: editingModel.id,
      modelName: modelForm.modelName, capability: modelForm.capability,
      contextLength: +modelForm.contextLength || null,
      priceIn: +modelForm.priceIn, priceOut: +modelForm.priceOut, status: modelForm.status,
    });
    setEditingModel(null); setModelErrors({});
    message.success('模型已更新');
    load();
  };

  const openCreateModel = (c: Channel) => {
    setCreateModelFor(c);
    setModelErrors({});
    setModelForm({ modelName: '', capability: 'chat', contextLength: '0', priceIn: '0', priceOut: '0', status: 1 });
  };

  const submitCreateModel = async () => {
    if (!createModelFor) return;
    if (!modelForm.modelName.trim()) { setModelErrors({ modelName: '请输入上游模型名' }); return; }
    await api('POST', '/channels/models/create', {
      channelId: createModelFor.id,
      modelName: modelForm.modelName, capability: modelForm.capability,
      contextLength: +modelForm.contextLength || null,
      priceIn: +modelForm.priceIn, priceOut: +modelForm.priceOut, status: modelForm.status,
    });
    setCreateModelFor(null); setModelErrors({});
    message.success('模型已添加');
    load();
  };

  const removeModel = (m: Model) => {
    modal.confirm({
      title: `删除模型 ${m.modelName}？`,
      content: '引用该模型的路由候选将失效，请先在路由管理中调整。',
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => { await api('POST', '/models/delete', { id: m.id }); message.success('模型已删除'); load(); },
    });
  };

  return (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 20, alignItems: 'start' }}>
      <div style={{ gridColumn: '1 / -1', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
        <Input allowClear
          prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)', marginRight: 2 }} />}
          placeholder="搜索 编码 / 名称 / 厂商 / 地址 / 模型名"
          value={keyword} onChange={(e) => setKeyword(e.target.value)}
          style={{ maxWidth: 380 }} />
        <div style={{ display: 'flex', gap: 10 }}>
          <button className="btn-ghost" onClick={toggleAll} style={ghostBtn}>
            <i className={`fa-solid fa-${allExpanded ? 'chevron-up' : 'chevron-down'}`} style={{ marginRight: 6 }} />
            {allExpanded ? '全部收起' : '全部展开'}
          </button>
          <button className="btn-ghost" onClick={probeAll} style={ghostBtn}><i className="fa-solid fa-heart-pulse" style={{ marginRight: 6 }} />批量探测</button>
          <button className="btn-primary" onClick={() => { setForm(freshCreateForm()); setErrors({}); setCreateOpen(true); }} style={primaryBtn}><i className="fa-solid fa-plus" style={{ marginRight: 6 }} />新建渠道</button>
        </div>
      </div>
      {visible.map((c, i) => (
        <div key={c.id} className="gw-card" style={{ overflow: 'hidden', animationDelay: `${i * 60}ms` }}>
          <div style={{ padding: '16px 20px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', borderBottom: '1px solid var(--border)' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0 }}>
              <StatusDot state={toState(c.status === 0 ? 'disabled' : c.status === 2 ? 'unconfigured' : 'online')} />
              <div style={{ minWidth: 0 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span style={{ fontWeight: 500, fontSize: 14 }}>{c.name}</span>
                  <code className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 4, padding: '2px 6px' }}>{c.code}</code>
                  <span className="badge" style={{ borderColor: 'var(--border-strong)', color: 'var(--text-secondary)' }}>{c.provider}</span>
                </div>
                <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginTop: 4, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{c.baseUrl || '进程内 · 不发起网络调用'}</div>
              </div>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, flex: 'none' }}>
              <span className="badge" style={{ borderColor: `${stateColor(c.status === 1 ? 'online' : c.status === 2 ? 'unconfigured' : 'disabled')}66`, color: stateColor(c.status === 1 ? 'online' : c.status === 2 ? 'unconfigured' : 'disabled') }}>
                {stateText[c.status === 1 ? 'online' : c.status === 2 ? 'unconfigured' : 'disabled']}
              </span>
              <button className="btn-ghost" title={expanded[c.id] ? '收起' : '展开模型'}
                onClick={() => setExpanded((p) => ({ ...p, [c.id]: !p[c.id] }))}
                style={{ ...miniBtn, color: 'var(--text-secondary)' }}>
                <i className={`fa-solid fa-chevron-${expanded[c.id] ? 'up' : 'down'}`} />
              </button>
            </div>
          </div>
          {probeResults[c.id] && (() => {
            const okResult = probeResults[c.id].startsWith('在线');
            return (
              <div className="fade-up" style={{
                padding: '6px 20px', fontSize: 11, lineHeight: 1.6,
                color: okResult ? 'var(--success)' : 'var(--danger)',
                background: okResult ? 'rgba(5,150,105,.08)' : 'rgba(225,29,72,.08)',
                borderBottom: '1px solid var(--border)', wordBreak: 'break-all',
              }}>
                <i className={`fa-solid ${okResult ? 'fa-circle-check' : 'fa-triangle-exclamation'}`} style={{ marginRight: 6 }} />
                {probeResults[c.id]}
              </div>
            );
          })()}
          <div style={{ padding: '12px 20px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 11, borderBottom: '1px solid var(--border)' }} className="mono">
            <span style={{ color: 'var(--text-muted)' }}><i className="fa-solid fa-key" style={{ color: 'var(--warning)', marginRight: 6 }} />{c.credentialMasked}</span>
            <div style={{ display: 'flex', gap: 6 }}>
              <button className="btn-ghost" onClick={() => probe(c.id)} style={miniBtn}><i className="fa-solid fa-heart-pulse" style={{ marginRight: 4 }} />探测</button>
              <button className="btn-ghost" onClick={() => clone(c)} style={miniBtn}><i className="fa-regular fa-clone" style={{ marginRight: 4 }} />克隆</button>
              <button className="btn-primary" onClick={() => openEdit(c)} style={miniBtn}><i className="fa-solid fa-pen" style={{ marginRight: 4 }} />编辑</button>
              <button className="btn-ghost" onClick={() => toggle(c)} style={miniBtn} title="启停"><i className="fa-solid fa-power-off" /></button>
              <button className="btn-danger" onClick={() => remove(c)} style={miniBtn} title="删除"><i className="fa-solid fa-trash" /></button>
            </div>
          </div>
          {expanded[c.id] && <>
          <table className="gw-table" style={{ width: '100%', fontSize: 12 }}>
            <thead><tr>{['上游模型', '能力', '上下文', '单价 元/M（入/出）', '状态', ''].map((h, idx) => (
              <th key={h} style={{ textAlign: idx === 5 ? 'right' : 'left', padding: '8px 20px', fontWeight: 400 }}>{h}</th>
            ))}</tr></thead>
            <tbody className="mono">
              {(models[c.id] ?? []).map((m) => (
                <tr key={m.id}>
                  <td style={{ padding: '8px 20px', color: 'var(--text-primary)' }}>{m.modelName}</td>
                  <td><span className="badge" style={{ borderColor: 'var(--border-strong)', color: 'var(--text-secondary)' }}>{m.capability}</span></td>
                  <td style={{ color: 'var(--text-secondary)' }}>{m.contextLength ? `${Math.round(m.contextLength / 1000)}k` : '—'}</td>
                  <td style={{ color: 'var(--text-secondary)' }}>{m.priceIn} / {m.priceOut}</td>
                  <td style={{ color: m.status ? 'var(--success)' : 'var(--text-muted)' }}>{m.status ? '启用' : '停用'}</td>
                  <td style={{ textAlign: 'right', paddingRight: 20, display: 'flex', gap: 12, justifyContent: 'flex-end' }}>
                    <a onClick={() => { setEditingModel(m); setModelErrors({}); setModelForm({ modelName: m.modelName, capability: m.capability, contextLength: String(m.contextLength ?? 0), priceIn: String(m.priceIn), priceOut: String(m.priceOut), status: m.status }); }} style={{ color: 'var(--text-secondary)' }}>
                      <i className="fa-solid fa-pen" style={{ fontSize: 11 }} />
                    </a>
                    <a onClick={() => removeModel(m)} style={{ color: 'var(--text-secondary)' }}>
                      <i className="fa-solid fa-trash" style={{ fontSize: 11 }} />
                    </a>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div style={{ borderTop: '1px solid var(--border)', padding: '8px 20px', display: 'flex', justifyContent: 'flex-end' }}>
            <button className="btn-primary" onClick={() => openCreateModel(c)} style={miniBtn}><i className="fa-solid fa-plus" style={{ marginRight: 4 }} />新增模型</button>
          </div>
          </>}
        </div>
      ))}
      {visible.length === 0 && (
        <div className="gw-card fade-up" style={{ gridColumn: '1 / -1' }}>
          <EmptyState icon="fa-server" title="无匹配渠道" hint={kw ? `关键字「${kw}」没有命中任何渠道或模型` : '新建渠道并接入上游模型后在此展示'} />
        </div>
      )}

      <div className="gw-card" style={{ gridColumn: '1 / -1' }}>
        <Pager page={page} size={size} total={total} sizes={['8', '16', '32', '64']} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      {/* 新建渠道 */}
      <Modal open={createOpen} title="新建渠道" onCancel={() => setCreateOpen(false)} onOk={submitCreate} okText="创建" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ChannelForm form={form} setForm={setFormClean} errors={errors} providers={providers} />
      </Modal>

      {/* 编辑渠道 */}
      <Modal open={!!editChannel} title={`编辑渠道 · ${editChannel?.code ?? ''}`} onCancel={() => setEditChannel(null)} onOk={submitEdit} okText="保存" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ChannelForm form={form} setForm={setFormClean} editing errors={errors} providers={providers} />
      </Modal>

      {/* 新建模型 */}
      <Modal open={!!createModelFor} title={`新建模型 · ${createModelFor?.code ?? ''}`} onCancel={() => { setCreateModelFor(null); setModelErrors({}); }} onOk={submitCreateModel} okText="添加" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ModelFields form={modelForm} setForm={setModelFormClean} errors={modelErrors} />
      </Modal>

      {/* 编辑模型 */}
      <Modal open={!!editingModel} title={`编辑模型 · ${editingModel?.modelName ?? ''}`} onCancel={() => setEditingModel(null)} onOk={saveModelEdit} okText="保存" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ModelFields form={modelForm} setForm={setModelFormClean} errors={modelErrors} />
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

/** 模型表单字段（新建/编辑共用） */
function ModelFields({ form, setForm, errors }: {
  form: { modelName: string; capability: string; contextLength: string; priceIn: string; priceOut: string; status: number };
  setForm: (f: any) => void;
  errors?: Record<string, string>;
}) {
  const err = (k: string) => errors?.[k];
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      <Field label="上游模型名" en="model_name" required error={err('modelName')}>
        <Input value={form.modelName} onChange={(e) => setForm({ ...form, modelName: e.target.value })}
          placeholder="如 glm-4-flash" className="mono" status={err('modelName') ? 'error' : undefined} />
      </Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="能力" en="capability">
          <Select style={{ width: '100%' }} value={form.capability} onChange={(v) => setForm({ ...form, capability: v })}
            options={CAPABILITIES.map((c) => ({ value: c.value, label: cnEn(c.cn, c.value) }))} />
        </Field>
        <Field label="上下文长度" en="context_length" hint="0 = 未知">
          <InputNumber style={{ width: '100%' }} min={0} step={1000} addonAfter="tokens" value={+form.contextLength || 0}
            onChange={(v) => setForm({ ...form, contextLength: String(v ?? 0) })} className="mono" />
        </Field>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="输入单价" en="price_in" hint="元 / 百万 tokens">
          <InputNumber style={{ width: '100%' }} min={0} step={0.1} value={+form.priceIn} onChange={(v) => setForm({ ...form, priceIn: String(v ?? 0) })} className="mono" />
        </Field>
        <Field label="输出单价" en="price_out" hint="元 / 百万 tokens">
          <InputNumber style={{ width: '100%' }} min={0} step={0.1} value={+form.priceOut} onChange={(v) => setForm({ ...form, priceOut: String(v ?? 0) })} className="mono" />
        </Field>
      </div>
      <Field label="状态" en="status">
        <Select style={{ width: '100%' }} value={form.status} onChange={(v) => setForm({ ...form, status: v })}
          options={[{ value: 1, label: '启用' }, { value: 0, label: '停用' }]} />
      </Field>
    </div>
  );
}

const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '8px 14px' };
const ghostBtn: React.CSSProperties = { fontSize: 12, padding: '8px 14px' };
const miniBtn: React.CSSProperties = { ...primaryBtn, fontSize: 11, padding: '4px 10px' };
const okBtn: React.CSSProperties = {};
