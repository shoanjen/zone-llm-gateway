import { useEffect, useRef, useState } from 'react';
import { Drawer, Input, InputNumber, Select, App, Modal, Segmented } from 'antd';
import Field, { cnEn } from './Field';
import Pager from './Pager';
import api from '../api/client';

export interface ModelRow {
  id: number; channelId: number; modelName: string; capability: string;
  contextLength?: number; priceIn: number; priceOut: number; status: number; remark?: string;
}

/** 模型能力 */
const CAPABILITIES = [
  { value: 'chat', cn: '对话' },
  { value: 'vision', cn: '视觉' },
  { value: 'embedding', cn: '向量嵌入' },
] as const;

export interface DrawerChannel {
  id: number;
  code: string;
  name: string;
}

/** 模型工作台（规模化治理）：模型名搜索 + 能力筛选 + 后端分页（POST /models/page）+ 新增/编辑/删除。 */
export default function ModelsDrawer({ channel, open, onClose, onChanged }: {
  channel: DrawerChannel | null;
  open: boolean;
  onClose: () => void;
  onChanged: () => void;
}) {
  const [rows, setRows] = useState<ModelRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [keyword, setKeyword] = useState('');
  const [search, setSearch] = useState('');
  const [capFilter, setCapFilter] = useState<'all' | string>('all');
  const [loading, setLoading] = useState(false);
  const [editingModel, setEditingModel] = useState<ModelRow | null>(null);
  const [createFor, setCreateFor] = useState<DrawerChannel | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [modelForm, setModelForm] = useState({ modelName: '', capability: 'chat', contextLength: '0', priceIn: '0', priceOut: '0', status: 1 });
  const { message, modal } = App.useApp();
  const loadSeq = useRef(0);

  useEffect(() => {
    if (!open) return;
    setPage(1); setKeyword(''); setSearch(''); setCapFilter('all');
    setCreateFor(null); setEditingModel(null); setErrors({});
  }, [open, channel?.id]);

  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    if (!open || !channel) return;
    const seq = ++loadSeq.current;
    setLoading(true);
    try {
      const out = await api<{ total: number; records: ModelRow[] }>('POST', '/models/page', {
        channelId: channel.id,
        page,
        size,
        keyword: search || undefined,
        capability: capFilter === 'all' ? undefined : capFilter,
      });
      if (seq !== loadSeq.current) return; // 过期响应（慢于后发请求）丢弃
      setRows(out.records);
      setTotal(out.total);
      // 尾页删空：回退到有数据的页
      if (out.records.length === 0 && page > 1) { setPage(page - 1); return; }
    } finally {
      if (seq === loadSeq.current) setLoading(false);
    }
  };
  useEffect(() => { load(); }, [open, channel?.id, page, size, search, capFilter]);

  // 表单任意变更即清除错误提示（下次提交时重新校验）
  const setModelFormClean = (f: typeof modelForm) => { setModelForm(f); if (Object.keys(errors).length) setErrors({}); };

  const saveModelEdit = async () => {
    if (!editingModel) return;
    if (!modelForm.modelName.trim()) { setErrors({ modelName: '请输入上游模型名' }); return; }
    await api('POST', '/models/update', {
      id: editingModel.id,
      modelName: modelForm.modelName, capability: modelForm.capability,
      contextLength: +modelForm.contextLength,
      priceIn: +modelForm.priceIn, priceOut: +modelForm.priceOut, status: modelForm.status,
    });
    setEditingModel(null); setErrors({});
    message.success('模型已更新');
    load();
    onChanged();
  };

  const submitCreateModel = async () => {
    if (!createFor) return;
    if (!modelForm.modelName.trim()) { setErrors({ modelName: '请输入上游模型名' }); return; }
    await api('POST', '/channels/models/create', {
      channelId: createFor.id,
      modelName: modelForm.modelName, capability: modelForm.capability,
      contextLength: +modelForm.contextLength,
      priceIn: +modelForm.priceIn, priceOut: +modelForm.priceOut, status: modelForm.status,
    });
    setCreateFor(null); setErrors({});
    message.success('模型已添加');
    load();
    onChanged();
  };

  const removeModel = (m: ModelRow) => {
    modal.confirm({
      title: `删除模型 ${m.modelName}？`,
      content: '引用该模型的路由候选将失效，请先在路由管理中调整。',
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => { await api('POST', '/models/delete', { id: m.id }); message.success('模型已删除'); load(); onChanged(); },
    });
  };

  const openEdit = (m: ModelRow) => {
    setEditingModel(m); setErrors({});
    setModelForm({ modelName: m.modelName, capability: m.capability, contextLength: String(m.contextLength ?? 0), priceIn: String(m.priceIn), priceOut: String(m.priceOut), status: m.status });
  };

  const openCreate = () => {
    setCreateFor(channel); setErrors({});
    setModelForm({ modelName: '', capability: 'chat', contextLength: '0', priceIn: '0', priceOut: '0', status: 1 });
  };

  return (
    <Drawer
      open={open}
      onClose={onClose}
      width={760}
      title={(
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <i className="fa-solid fa-cubes" style={{ color: 'var(--primary)' }} />
          <span>模型工作台{channel ? ` · ${channel.name}` : ''}</span>
          <code className="mono" style={{ fontSize: 12, color: 'var(--text-muted)' }}>{channel?.code}</code>
        </div>
      )}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
          <Input
            allowClear
            prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)' }} />}
            placeholder="搜索模型名"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            style={{ width: 220 }}
          />
          <Segmented
            value={capFilter}
            onChange={(v) => { setCapFilter(v as string); setPage(1); }}
            options={[{ label: '全部', value: 'all' }, ...CAPABILITIES.map((c) => ({ label: c.cn, value: c.value }))]}
          />
          <span style={{ marginLeft: 'auto' }} />
          <button className="btn-primary" onClick={openCreate} style={{ fontSize: 12, padding: '6px 12px' }}>
            <i className="fa-solid fa-plus" style={{ marginRight: 4 }} />新增模型
          </button>
        </div>

        <div className="gw-card" style={{ overflow: 'hidden' }}>
          <table className="gw-table" style={{ width: '100%', fontSize: 12 }}>
            <thead>
              <tr>{['上游模型', '能力', '上下文', '单价 元/M（入/出）', '状态', ''].map((h, idx) => (
                <th key={h || idx} style={{ textAlign: idx === 5 ? 'right' : 'left', padding: '8px 14px', fontWeight: 400 }}>{h}</th>
              ))}</tr>
            </thead>
            <tbody className="mono" style={{ opacity: loading ? 0.55 : 1 }}>
              {rows.map((m) => (
                <tr key={m.id}>
                  <td style={{ padding: '10px 14px', color: 'var(--text-primary)' }}>{m.modelName}</td>
                  <td><span className="badge" style={{ borderColor: 'var(--border-strong)', color: 'var(--text-secondary)' }}>{m.capability}</span></td>
                  <td style={{ color: 'var(--text-secondary)' }}>{m.contextLength ? `${Math.round(m.contextLength / 1000)}k` : '—'}</td>
                  <td style={{ color: 'var(--text-secondary)' }}>{m.priceIn} / {m.priceOut}</td>
                  <td style={{ color: m.status ? 'var(--success)' : 'var(--text-muted)' }}>{m.status ? '启用' : '停用'}</td>
                  <td style={{ textAlign: 'right', padding: '10px 14px', display: 'flex', gap: 12, justifyContent: 'flex-end' }}>
                    <a onClick={() => openEdit(m)} style={{ color: 'var(--text-secondary)' }}><i className="fa-solid fa-pen" style={{ fontSize: 11 }} /></a>
                    <a onClick={() => removeModel(m)} style={{ color: 'var(--text-secondary)' }}><i className="fa-solid fa-trash" style={{ fontSize: 11 }} /></a>
                  </td>
                </tr>
              ))}
              {rows.length === 0 && (
                <tr><td colSpan={6} style={{ padding: '36px', textAlign: 'center', color: 'var(--text-muted)', fontSize: 12 }}>
                  {search || capFilter !== 'all' ? '没有匹配的模型——调整搜索或筛选条件' : '暂无模型——点击右上角「新增模型」登记第一个'}
                </td></tr>
              )}
            </tbody>
          </table>
          <Pager page={page} size={size} total={total} sizes={['10', '20', '50', '100']}
            onChange={(p, s) => { setPage(p); setSize(s); }} />
        </div>
      </div>

      {/* 新建模型 */}
      <Modal open={!!createFor} title={`新建模型 · ${createFor?.code ?? ''}`} onCancel={() => { setCreateFor(null); setErrors({}); }} onOk={submitCreateModel} okText="添加" cancelText="取消" width={520}>
        <ModelFields form={modelForm} setForm={setModelFormClean} errors={errors} />
      </Modal>

      {/* 编辑模型 */}
      <Modal open={!!editingModel} title={`编辑模型 · ${editingModel?.modelName ?? ''}`} onCancel={() => setEditingModel(null)} onOk={saveModelEdit} okText="保存" cancelText="取消" width={520}>
        <ModelFields form={modelForm} setForm={setModelFormClean} errors={errors} />
      </Modal>
    </Drawer>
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
