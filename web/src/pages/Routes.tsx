import { useEffect, useState } from 'react';
import { Drawer, InputNumber, Switch, Button, Select, Input, Modal, App } from 'antd';
import { DeleteOutlined, PlusOutlined } from '@ant-design/icons';
import { useLocation } from 'react-router-dom';
import Field from '../components/Field';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

interface Target { channelId: number; modelId: number; priority: number; weight: number; degraded: number; enabled: number; }
interface Route { id: number; alias: string; name?: string; maxFailover: number; status: number; remark?: string; targets: Target[]; refCount?: number; }
interface ChannelOption { id: number; code: string; name: string; provider: string; status: number; }
interface ModelOption { id: number; channelId: number; modelName: string; status: number; }

const EMPTY_CREATE = { alias: '', name: '', maxFailover: '3', remark: '' };

/** 路由管理：别名 CRUD + 整链编辑（拖拽排序/候选增删/启停/删除），保存热生效（FR-07） */
export default function RoutePages() {
  const [routes, setRoutes] = useState<Route[]>([]);
  const [channels, setChannels] = useState<ChannelOption[]>([]);
  const [models, setModels] = useState<Record<number, ModelOption[]>>({});
  const [editing, setEditing] = useState<Route | null>(null);
  const [draft, setDraft] = useState<Target[]>([]);
  const [dragIdx, setDragIdx] = useState<number | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState({ ...EMPTY_CREATE });
  // 路由名称未手动修改时自动跟随别名输入（用户改过后不再覆盖）
  const [nameTouched, setNameTouched] = useState(false);
  const [createErrors, setCreateErrors] = useState<Record<string, string>>({});
  // 新增候选的暂存选择
  const [pick, setPick] = useState<{ channelId: number | null; modelId: number | null }>({ channelId: null, modelId: null });
  // 标准分页 + 后端 keyword 检索
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  const { pathname } = useLocation();
  // 静态 message/Modal.confirm 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message, modal } = App.useApp();

  // 关键字 debounce 300ms → 后端检索并回第一页
  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    const out = await api<{ total: number; records: Route[] }>('POST', '/routes/page', { page, size, keyword: search || undefined });
    setRoutes(out.records);
    setTotal(out.total);
    // 渠道下拉数据源（编辑链抽屉）：一次性拉全量（size=500 覆盖）
    const cp = await api<{ total: number; records: ChannelOption[] }>('POST', '/channels/page', { page: 1, size: 500 });
    setChannels(cp.records);
    for (const c of cp.records) {
      const ms = await api<ModelOption[]>('GET', `/channels/${c.id}/models`);
      setModels((prev) => ({ ...prev, [c.id]: ms }));
    }
  };
  useEffect(() => { load(); }, [page, size, search]);
  // 路由切换时关闭抽屉/弹窗（避免遮罩挡住侧边栏）
  useEffect(() => { setEditing(null); setCreateOpen(false); setCreateErrors({}); setNameTouched(false); }, [pathname]);

  const codeOf = (id: number) => channels.find((c) => c.id === id)?.code ?? String(id);
  const modelOf = (id: number) => {
    for (const k of Object.keys(models)) {
      const m = models[Number(k)]?.find((x) => x.id === id);
      if (m) return m.modelName;
    }
    return String(id);
  };

  const openDrawer = (r: Route) => { setEditing(r); setDraft([...r.targets]); setPick({ channelId: null, modelId: null }); };

  const save = async () => {
    if (!editing) return;
    // 基础信息与整链一并保存（此前仅保存 targets，maxFailover/remark/name 改动会被丢弃）
    await api('POST', '/routes/update', {
      id: editing.id,
      name: (editing.name ?? '').trim() || editing.alias,
      maxFailover: editing.maxFailover,
      remark: editing.remark,
    });
    await api('POST', '/routes/targets', { routeId: editing.id, targets: draft });
    message.success('已保存（5s 内热生效）');
    setEditing(null);
    load();
  };

  const createRoute = async () => {
    const alias = createForm.alias.trim();
    const name = createForm.name.trim();
    if (!alias || !name) {
      setCreateErrors({ ...(alias ? {} : { alias: '请输入对外模型别名' }), ...(name ? {} : { name: '请输入路由名称' }) });
      message.warning('请填写必填项');
      return;
    }
    await api('POST', '/routes/create', {
      alias,
      name,
      maxFailover: +createForm.maxFailover || 3,
      remark: createForm.remark,
      status: 1,
    });
    message.success(`路由「${name}」已创建（别名 ${alias}，请编辑容灾链后启用）`);
    setCreateOpen(false); setCreateErrors({}); setNameTouched(false);
    setCreateForm({ ...EMPTY_CREATE });
    load();
  };

  const toggleRoute = async (r: Route) => {
    await api('POST', '/routes/update', { id: r.id, status: r.status ? 0 : 1 });
    message.success(r.status ? '已停用（/v1/models 同步移除）' : '已启用');
    load();
  };

  const deleteRoute = async (r: Route) => {
    modal.confirm({
      title: `删除路由「${r.name || r.alias}」？`,
      content: '将同时删除全部候选；下游调用该别名将返回 model_not_found。',
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => { await api('POST', '/routes/delete', { id: r.id }); message.success('已删除'); load(); },
    });
  };

  const reorder = (from: number, to: number) => {
    if (from === to) return;
    const next = [...draft];
    const [moved] = next.splice(from, 1);
    next.splice(to, 0, moved);
    next.forEach((t, i) => (t.priority = (i + 1) * 100));
    setDraft(next);
  };

  const addCandidate = () => {
    if (!pick.channelId || !pick.modelId) { message.warning('请选择渠道与模型'); return; }
    const dup = draft.some((t) => t.channelId === pick.channelId && t.modelId === pick.modelId);
    if (dup) { message.warning('该渠道×模型已在链中'); return; }
    setDraft([...draft, {
      channelId: pick.channelId, modelId: pick.modelId,
      priority: (draft.length + 1) * 100, weight: 100, degraded: 0, enabled: 1,
    }]);
    setPick({ channelId: null, modelId: null });
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 20 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
        <Input allowClear prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)' }} />}
          placeholder="搜索 名称 / 别名 / 备注" value={keyword} onChange={(e) => setKeyword(e.target.value)} style={{ width: 240 }} />
        <button className="btn-primary" onClick={() => setCreateOpen(true)} style={primaryBtn}>
          <PlusOutlined style={{ marginRight: 6 }} />新建路由
        </button>
      </div>

      {routes.map((r, i) => (
        <div key={r.id} className="gw-card" style={{ overflow: 'hidden', animationDelay: `${i * 60}ms` }}>
          <div style={{ padding: '14px 20px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', borderBottom: '1px solid var(--border)' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <span style={{ fontSize: 14, fontWeight: 600, color: r.status ? 'var(--text-primary)' : 'var(--text-muted)' }}>{r.name || r.alias}</span>
              <code className="mono" style={{ fontSize: 12, padding: '1px 8px', borderRadius: 5, background: 'var(--bg-elevated)', border: '1px solid var(--border)', color: r.status ? 'var(--primary)' : 'var(--text-muted)' }}>{r.alias}</code>
              <span className="badge" style={{ borderColor: r.status ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: r.status ? 'var(--success)' : 'var(--text-muted)' }}>{r.status ? '启用' : '停用'}</span>
              <span className="mono" style={{ fontSize: 10, color: (r.refCount ?? 0) > 0 ? 'var(--primary)' : 'var(--text-muted)', background: (r.refCount ?? 0) > 0 ? 'var(--brand-light)' : 'var(--bg-elevated)', border: `1px solid ${(r.refCount ?? 0) > 0 ? 'var(--brand-border)' : 'var(--border)'}`, borderRadius: 5, padding: '1px 7px' }}>
                被 {r.refCount ?? 0} 个应用/密钥引用
              </span>
              <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>maxFailover={r.maxFailover} · {r.remark || '—'}</span>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <button className="btn-ghost" onClick={() => openDrawer(r)} style={ghostBtn}><i className="fa-solid fa-pen" style={{ marginRight: 4 }} />编辑链</button>
              <button className="btn-ghost" onClick={() => toggleRoute(r)} style={ghostBtn}>{r.status ? '停用' : '启用'}</button>
              <button className="btn-ghost" onClick={() => deleteRoute(r)} style={{ ...ghostBtn, color: 'var(--danger)' }}><i className="fa-solid fa-trash" /></button>
            </div>
          </div>
          <div style={{ padding: '16px 20px', display: 'flex', alignItems: 'center', flexWrap: 'wrap', rowGap: 8 }}>
            {r.targets.length === 0 && <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>暂无候选（链为空，调用将返回 model_not_found）——点击「编辑链」添加</span>}
            {r.targets.map((t, idx) => (
              <span key={idx} style={{ display: 'inline-flex', alignItems: 'center' }}>
                {idx > 0 && <i className="fa-solid fa-arrow-right-long" style={{ color: 'var(--text-muted)', fontSize: 12, margin: '0 8px' }} />}
                <span className="mono" style={{
                  display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 11,
                  background: 'var(--bg-elevated)', borderRadius: 8, padding: '6px 10px',
                  border: `1px solid ${t.degraded ? 'rgba(217,119,6,.4)' : 'var(--border)'}`,
                }}>
                  <span style={{ color: 'var(--text-muted)' }}>{t.priority}</span>
                  <span style={{ color: 'var(--text-primary)' }}>{codeOf(t.channelId)}</span>
                  <span style={{ color: 'var(--text-muted)' }}>/</span>
                  <span style={{ color: t.degraded ? 'var(--warning)' : 'var(--primary)' }}>{modelOf(t.modelId)}</span>
                  {!!t.degraded && <span style={{ fontSize: 9, padding: '1px 4px', borderRadius: 4, background: 'rgba(217,119,6,.15)', color: 'var(--warning)' }}>DEGRADED</span>}
                </span>
              </span>
            ))}
          </div>
        </div>
      ))}

      {routes.length === 0 && (
        <div className="gw-card fade-up">
          <EmptyState icon="fa-diagram-project" title="无匹配路由" hint={search ? `关键字「${search}」没有命中任何名称 / 别名 / 备注` : '新建路由并编辑容灾链后在此展示'} />
        </div>
      )}

      <div className="gw-card">
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      {/* 整链编辑抽屉 */}
      <Drawer open={!!editing} onClose={() => setEditing(null)} width={560} title={<span>编辑容灾链 · <span style={{ fontSize: 13, fontWeight: 500, color: 'var(--text-primary)' }}>{editing?.name || editing?.alias}</span> <code className="mono" style={{ color: 'var(--primary)', fontSize: 12 }}>{editing?.alias}</code></span>}
        footer={<div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
          <Button onClick={() => setEditing(null)}>取消</Button>
          <Button type="primary" onClick={save}>
            <i className="fa-solid fa-floppy-disk" style={{ marginRight: 6 }} />保存（热生效）
          </Button>
        </div>}>
        <p style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 0 }}>拖拽候选调整优先级（上=先试）；priority 保存时按顺序重排</p>
        <div className="mono" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {draft.map((t, idx) => (
            <div key={idx} draggable
              onDragStart={(e) => { e.dataTransfer.effectAllowed = 'move'; setDragIdx(idx); (e.currentTarget as HTMLElement).style.opacity = '.4'; }}
              onDragEnd={(e) => { (e.currentTarget as HTMLElement).style.opacity = ''; setDragIdx(null); }}
              onDragOver={(e) => e.preventDefault()}
              onDrop={(e) => { e.preventDefault(); reorder(dragIdx ?? idx, idx); }}
              style={{ display: 'flex', alignItems: 'center', gap: 10, background: 'var(--bg-card)', border: '1px solid var(--border)', borderRadius: 8, padding: '10px 12px', cursor: 'grab' }}>
              <i className="fa-solid fa-grip-vertical" style={{ color: 'var(--text-muted)', fontSize: 12 }} />
              <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>p{t.priority}</span>
              <span style={{ fontSize: 12, color: 'var(--text-primary)', flex: 1 }}>
                {codeOf(t.channelId)} <span style={{ color: 'var(--text-muted)' }}>/</span> <span style={{ color: t.degraded ? 'var(--warning)' : 'var(--primary)' }}>{modelOf(t.modelId)}</span>
                {!!t.degraded && <span style={{ fontSize: 9, padding: '1px 4px', borderRadius: 4, background: 'rgba(217,119,6,.15)', color: 'var(--warning)', marginLeft: 6 }}>DEGRADED</span>}
              </span>
              <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>w</span>
              <InputNumber size="small" min={1} value={t.weight} onChange={(v) => setDraft(draft.map((d, i) => i === idx ? { ...d, weight: v ?? 100 } : d))} style={{ width: 64 }} />
              <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>degraded</span>
              <Switch size="small" checked={!!t.degraded} onChange={(v) => setDraft(draft.map((d, i) => i === idx ? { ...d, degraded: v ? 1 : 0 } : d))} />
              <a onClick={() => setDraft(draft.filter((_, i) => i !== idx))} style={{ color: 'var(--text-muted)' }}><DeleteOutlined /></a>
            </div>
          ))}
        </div>
        {/* 新增候选 */}
        <div style={{ marginTop: 16, padding: 12, border: '1px dashed var(--border-strong)', borderRadius: 8 }}>
          <div style={{ fontSize: 11, color: 'var(--text-muted)', marginBottom: 8 }}><i className="fa-solid fa-plus" />添加候选</div>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <Select style={{ width: 170 }} size="small" placeholder="渠道"
              value={pick.channelId ?? undefined}
              onChange={(v) => setPick({ channelId: v, modelId: null })}
              options={channels.filter((c) => c.status === 1).map((c) => ({ value: c.id, label: `${c.name} (${c.code})` }))} />
            <Select style={{ width: 210 }} size="small" placeholder="上游模型"
              value={pick.modelId ?? undefined}
              onChange={(v) => setPick({ ...pick, modelId: v })}
              options={(pick.channelId ? models[pick.channelId] ?? [] : []).map((m) => ({ value: m.id, label: m.modelName }))} />
            <Button size="small" type="primary" onClick={addCandidate}
              style={{ background: 'rgba(79,70,229,.2)', borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)' }}>添加</Button>
          </div>
        </div>
        <div style={{ marginTop: 14, display: 'flex', flexDirection: 'column', gap: 12 }}>
          <Field label="路由名称" en="name" hint="列表展示用，可随时修改；不影响下游调用（下游仍按别名调用）">
            <Input value={editing?.name ?? ''} placeholder="路由名称"
              onChange={(e) => setEditing(editing ? { ...editing, name: e.target.value } : editing)} />
          </Field>
          <Field label="单请求最大切换" en="max_failover" hint="调用失败时单次请求最多尝试的候选数">
            <InputNumber min={1} max={10} className="mono" value={editing?.maxFailover ?? 3}
              onChange={(v) => setEditing(editing ? { ...editing, maxFailover: v ?? 3 } : editing)} style={{ width: 100 }} />
          </Field>
          <Field label="备注" en="remark">
            <Input value={editing?.remark ?? ''} placeholder="用途说明"
              onChange={(e) => setEditing(editing ? { ...editing, remark: e.target.value } : editing)} />
          </Field>
        </div>
      </Drawer>

      {/* 新建路由 */}
      <Modal open={createOpen} title="新建路由" onCancel={() => { setCreateOpen(false); setCreateErrors({}); setNameTouched(false); }} onOk={createRoute}
        okText="创建" cancelText="取消" okButtonProps={{ style: { background: 'rgba(79,70,229,.2)', borderColor: 'rgba(79,70,229,.4)' } }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          <Field label="对外模型别名" en="alias" required error={createErrors.alias}>
            <Input value={createForm.alias} onChange={(e) => { const alias = e.target.value; setCreateForm({ ...createForm, alias, name: nameTouched ? createForm.name : alias }); setCreateErrors({}); }}
              placeholder="如 gpt-4o-mini（下游以该名称调用）" className="mono" status={createErrors.alias ? 'error' : undefined} />
          </Field>
          <Field label="路由名称" en="name" required error={createErrors.name} hint="列表展示用，创建后可修改；默认跟随别名">
            <Input value={createForm.name} onChange={(e) => { setCreateForm({ ...createForm, name: e.target.value }); setNameTouched(true); setCreateErrors({}); }}
              placeholder="如 文本主力链" status={createErrors.name ? 'error' : undefined} />
          </Field>
          <Field label="单请求最大切换" en="max_failover" hint="调用失败时单次请求最多尝试的候选数">
            <InputNumber min={1} max={10} value={+createForm.maxFailover}
              onChange={(v) => setCreateForm({ ...createForm, maxFailover: String(v ?? 3) })} style={{ width: 120 }} className="mono" />
          </Field>
          <Field label="备注" en="remark">
            <Input value={createForm.remark} onChange={(e) => setCreateForm({ ...createForm, remark: e.target.value })} placeholder="用途说明" />
          </Field>
          <p style={{ fontSize: 11, color: 'var(--text-muted)', margin: 0 }}>
            创建后请进入「编辑链」添加候选（渠道×模型）并保存，否则该别名调用将返回 model_not_found。
          </p>
        </div>
      </Modal>
    </div>
  );
}

const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '7px 14px' };
const ghostBtn: React.CSSProperties = { fontSize: 12, padding: '6px 12px' };
