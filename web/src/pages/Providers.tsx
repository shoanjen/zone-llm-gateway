import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Modal, Input, Select, App } from 'antd';
import { StatusDot } from '../components/Icons';
import Field, { cnEn } from '../components/Field';
import Pager from '../components/Pager';
import { FALLBACK_PROVIDERS, type ProviderRecord } from '../providers';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

/** adapter 白名单（与后端 LlmUpstreamRegistry 已注册适配器一致） */
const ADAPTERS = [
  { value: 'openai_compat', cn: 'OpenAI 兼容', hint: '默认；任意 OpenAI 兼容端点' },
  { value: 'zhipu', cn: '智谱', hint: 'BigModel 专属适配' },
  { value: 'deepseek', cn: '深度求索', hint: 'DeepSeek 专属适配' },
  { value: 'siliconflow', cn: '硅基流动', hint: 'SiliconFlow 专属适配' },
  { value: 'mock', cn: 'Mock 模拟', hint: '进程内演示/压测，不发起网络调用' },
] as const;

const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '8px 14px' };
const miniBtn: React.CSSProperties = { ...primaryBtn, fontSize: 11, padding: '4px 10px' };
const okBtn: React.CSSProperties = {};

interface FormState {
  code: string; displayName: string; adapter: string;
  baseUrl: string; envKey: string; status: number; remark: string;
  /** 选填 API Key：保存后自动写入工作区根 .env（编辑态恒为空=不回显不改动） */
  apiKey: string;
}
const emptyForm: FormState = {
  code: '', displayName: '', adapter: 'openai_compat',
  baseUrl: '', envKey: '', status: 1, remark: '', apiKey: '',
};

/** 厂商管理（spec provider-management）：厂商主数据 CRUD/启停；渠道表单下拉的数据源 */
export default function Providers() {
  const [list, setList] = useState<ProviderRecord[]>([]);
  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<ProviderRecord | null>(null);
  const [form, setForm] = useState<FormState>(emptyForm);
  const [errors, setErrors] = useState<Record<string, string>>({});
  // 标准分页 + 后端 keyword 检索
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  const { pathname } = useLocation();
  const { message, modal } = App.useApp();

  // 关键字 debounce 300ms → 后端检索并回第一页
  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    try {
      const out = await api<{ total: number; records: ProviderRecord[] }>('POST', '/providers/page', { page, size, keyword: search || undefined });
      setList(out.records);
      setTotal(out.total);
    } catch {
      // 接口不可用时退化为内置清单（只读展示，写操作仍需接口）
      setList(FALLBACK_PROVIDERS);
      setTotal(FALLBACK_PROVIDERS.length);
    }
  };
  useEffect(() => { load(); }, [page, size, search]);
  useEffect(() => { setCreateOpen(false); setEditing(null); setErrors({}); }, [pathname]);

  const setFormClean = (f: FormState) => { setForm(f); if (Object.keys(errors).length) setErrors({}); };

  const validate = (isCreate: boolean) => {
    const e: Record<string, string> = {};
    if (isCreate && !form.code.trim()) e.code = '请输入厂商编码';
    if (isCreate && !/^[A-Za-z0-9_-]{1,16}$/.test(form.code.trim())) e.code = '1–16 位字母/数字/短横线/下划线（不限大小写）';
    if (!form.displayName.trim()) e.displayName = '请输入显示名';
    if (!form.adapter) e.adapter = '请选择适配器类型';
    setErrors(e);
    if (Object.keys(e).length) message.warning('请填写必填项');
    return Object.keys(e).length === 0;
  };

  const submitCreate = async () => {
    if (!validate(true)) return;
    await api('POST', '/providers/create', {
      code: form.code.trim(), displayName: form.displayName.trim(), adapter: form.adapter,
      baseUrl: form.baseUrl.trim() || null, envKey: form.envKey.trim() || null,
      status: form.status, remark: form.remark.trim() || null,
      apiKey: form.apiKey.trim() || null,
    });
    setCreateOpen(false); setForm(emptyForm); setErrors({});
    message.success('厂商已创建（渠道表单下拉立即可用）');
    load();
  };

  const submitEdit = async () => {
    if (!editing) return;
    if (!validate(false)) return;
    await api('POST', '/providers/update', {
      id: editing.id,
      displayName: form.displayName.trim(), adapter: form.adapter,
      baseUrl: form.baseUrl.trim() || null, envKey: form.envKey.trim() || null,
      status: form.status, remark: form.remark.trim() || null,
      apiKey: form.apiKey.trim() || null,
    });
    setEditing(null); setErrors({});
    message.success('厂商已更新');
    load();
  };

  const toggle = async (p: ProviderRecord) => {
    await api('POST', '/providers/update', { id: p.id, status: p.status === 1 ? 0 : 1 });
    message.success(p.status === 1 ? '厂商已停用（渠道表单下拉不再展示）' : '厂商已启用');
    load();
  };

  const remove = (p: ProviderRecord) => {
    modal.confirm({
      title: `删除厂商 ${p.code}？`,
      content: '被渠道引用的厂商无法删除；删除后该厂商不再出现在渠道表单下拉中。',
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => {
        try {
          await api('POST', '/providers/delete', { id: p.id });
          message.success('已删除');
          load();
        } catch (e) {
          message.error(e instanceof Error ? e.message : '删除失败（可能仍被渠道引用）');
        }
      },
    });
  };

  const openEdit = (p: ProviderRecord) => {
    setEditing(p); setErrors({});
    setForm({
      code: p.code, displayName: p.displayName, adapter: p.adapter,
      baseUrl: p.baseUrl ?? '', envKey: p.envKey ?? '',
      status: p.status, remark: p.remark ?? '', apiKey: '',
    });
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
        <Input allowClear prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)' }} />}
          placeholder="搜索 显示名 / 编码 / 适配器 / 地址" value={keyword} onChange={(e) => setKeyword(e.target.value)} style={{ width: 260 }} />
        <button className="btn-primary" onClick={() => { setForm(emptyForm); setErrors({}); setCreateOpen(true); }} style={primaryBtn}>
          <i className="fa-solid fa-plus" style={{ marginRight: 6 }} />新建厂商
        </button>
      </div>

      <div className="gw-card fade-up" style={{ overflow: 'hidden' }}>
        <table className="gw-table" style={{ width: '100%', fontSize: 12 }}>
          <thead><tr>{['显示名', '编码 code', '适配器 adapter', '默认 base_url', '默认凭据变量', '状态', ''].map((h, idx) => (
            <th key={h + idx} style={{ textAlign: idx === 6 ? 'right' : 'left', padding: '10px 20px', fontWeight: 400 }}>{h}</th>
          ))}</tr></thead>
          <tbody>
            {list.map((p) => (
              <tr key={p.code} className="mono">
                <td style={{ padding: '10px 20px' }}>
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
                    <StatusDot state={p.status === 1 ? 'online' : 'disabled'} />
                    <span style={{ color: 'var(--text-primary)', fontFamily: 'inherit' }}>{p.displayName}</span>
                  </span>
                </td>
                <td><code style={{ fontSize: 11, color: 'var(--text-secondary)', background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 4, padding: '2px 6px' }}>{p.code}</code></td>
                <td><span className="badge" style={{ borderColor: 'var(--border-strong)', color: 'var(--text-secondary)' }}>{p.adapter}</span></td>
                <td style={{ color: 'var(--text-muted)', maxWidth: 280, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{p.baseUrl || '—'}</td>
                <td style={{ color: 'var(--text-muted)' }}>{p.envKey || '—'}</td>
                <td><span className="badge" style={{ borderColor: p.status === 1 ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: p.status === 1 ? 'var(--success)' : 'var(--text-muted)' }}>{p.status === 1 ? '启用' : '停用'}</span></td>
                <td style={{ textAlign: 'right', paddingRight: 20, whiteSpace: 'nowrap' }}>
                  <button className="btn-ghost" onClick={() => openEdit(p)} style={{ ...miniBtn, marginRight: 8 }}><i className="fa-solid fa-pen" style={{ marginRight: 4 }} />编辑</button>
                  <button className="btn-ghost" onClick={() => toggle(p)} style={{ ...miniBtn, marginRight: 8 }} title="启停"><i className="fa-solid fa-power-off" /></button>
                  <button className="btn-danger" onClick={() => remove(p)} style={miniBtn} title="删除"><i className="fa-solid fa-trash" /></button>
                </td>
              </tr>
            ))}
            {list.length === 0 && (
              <tr><td colSpan={7} style={{ padding: 0 }}><EmptyState icon="fa-building" title="无匹配厂商" hint={search ? `关键字「${search}」没有命中任何厂商` : ''} /></td></tr>
            )}
          </tbody>
        </table>
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>
      <p className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>
        <i className="fa-solid fa-circle-info" style={{ marginRight: 6 }} />
        厂商是渠道「上游厂商」下拉的数据源；adapter 决定渠道流量走哪个适配器。被渠道引用的厂商不可删除。
      </p>

      <Modal open={createOpen} title="新建厂商" onCancel={() => setCreateOpen(false)} onOk={submitCreate} okText="创建" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ProviderForm form={form} setForm={setFormClean} errors={errors} />
      </Modal>
      <Modal open={!!editing} title={`编辑厂商 · ${editing?.code ?? ''}`} onCancel={() => setEditing(null)} onOk={submitEdit} okText="保存" cancelText="取消" okButtonProps={{ style: okBtn }}>
        <ProviderForm form={form} setForm={setFormClean} errors={errors} editing />
      </Modal>
    </div>
  );
}

/** 厂商表单（新建/编辑共用；code 创建后只读，对齐渠道 code 惯例） */
function ProviderForm({ form, setForm, errors, editing }: {
  form: FormState; setForm: (f: FormState) => void;
  errors: Record<string, string>; editing?: boolean;
}) {
  const err = (k: string) => errors[k];
  const isMock = form.adapter === 'mock';
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="厂商编码" en="code" required={!editing} error={err('code')} hint={editing ? '编码创建后不可修改' : '全局唯一，1–16 位字母/数字/短横线/下划线（不限大小写）'}>
          <Input value={form.code} disabled={editing} onChange={(e) => setForm({ ...form, code: e.target.value })}
            placeholder="moonshot" className="mono" status={err('code') ? 'error' : undefined} />
        </Field>
        <Field label="显示名" en="display_name" required error={err('displayName')} hint="渠道下拉展示「显示名 code」">
          <Input value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })}
            placeholder="如 月之暗面" status={err('displayName') ? 'error' : undefined} />
        </Field>
      </div>
      <Field label="适配器类型" en="adapter" required error={err('adapter')}
        hint={ADAPTERS.find((a) => a.value === form.adapter)?.hint}>
        <Select style={{ width: '100%' }} value={form.adapter} onChange={(v) => setForm({ ...form, adapter: v })}
          options={ADAPTERS.map((a) => ({ value: a.value, label: cnEn(a.cn, a.value) }))} />
      </Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="默认接口地址" en="base_url" hint="新建渠道时的占位默认值">
          <Input value={form.baseUrl} onChange={(e) => setForm({ ...form, baseUrl: e.target.value })}
            placeholder={isMock ? 'mock 无需填写' : 'https://api.moonshot.cn/v1'} className="mono" disabled={isMock} />
        </Field>
        <Field label="默认凭据变量" en="env_key" hint="ENV_REF 模式的占位变量名">
          <Input value={form.envKey} onChange={(e) => setForm({ ...form, envKey: e.target.value })}
            placeholder={isMock ? 'mock 无需凭据' : 'MOONSHOT_API_KEY'} className="mono" disabled={isMock} />
        </Field>
      </div>
      <Field label="API Key" en="api_key" hint={isMock ? 'mock 厂商无需凭据'
        : editing ? '选填；留空不改动根 .env 既有变量（保存后明文写入工作区根 .env，不入库不回显）'
        : '选填；保存后自动写入工作区根 .env，无需手工编辑该文件'}>
        <Input.Password value={form.apiKey} onChange={(e) => setForm({ ...form, apiKey: e.target.value })}
          placeholder={isMock ? 'mock 无需凭据' : editing ? '留空保持现有密钥不变' : '如 sk-…（选填）'}
          className="mono" disabled={isMock} />
      </Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="状态" en="status" hint="停用后渠道表单下拉不展示">
          <Select style={{ width: '100%' }} value={form.status} onChange={(v) => setForm({ ...form, status: v })}
            options={[{ value: 1, label: '启用' }, { value: 0, label: '停用' }]} />
        </Field>
        <Field label="备注" en="remark">
          <Input value={form.remark} onChange={(e) => setForm({ ...form, remark: e.target.value })} placeholder="选填" />
        </Field>
      </div>
    </div>
  );
}
