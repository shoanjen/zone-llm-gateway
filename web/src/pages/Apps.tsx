import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Modal, Input, InputNumber, Select, App, Dropdown } from 'antd';
import { KeyOutlined, PlusOutlined, CopyOutlined, CodeOutlined, MoreOutlined, DownOutlined, ApartmentOutlined, TeamOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import Field from '../components/Field';
import { BudgetLamp } from '../components/stats/panels';
import Pager from '../components/Pager';
import KeysDrawer from '../components/KeysDrawer';
import EmptyState from '../components/EmptyState';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

interface App {
  id: number; appCode: string; name: string; status: number;
  qpmLimit: number; concurrencyLimit: number;
  dailyTokenQuota: number; monthlyTokenQuota: number; remark?: string;
  defaultRouteId?: number | null; defaultRouteAlias?: string | null; defaultRouteName?: string | null; keyCount?: number;
  teamId?: number | null; teamName?: string | null;
  approvalKeyIssue?: boolean; approvalQuotaIncrease?: boolean;
}
interface TeamOpt { id: number; code: string; name: string; status: number; }
interface KeyRow { id: number; name: string; keyDisplay: string; status: number; lastUsedAt?: string; createdAt?: string;
  routeId?: number | null; routeAlias?: string | null; routeName?: string | null; }
interface RouteTarget { channelId: number; modelId: number; priority: number; weight: number; degraded: number; enabled: number; }
interface RouteOpt { id: number; alias: string; name?: string | null; maxFailover: number; remark?: string | null; targets: RouteTarget[]; }
interface ChannelLite { id: number; code: string; }
interface ModelLite { id: number; modelName: string; }

/** 路由回显：优先「名称（别名）」，名称缺省或与别名相同时仅显示别名 */
const routeLabel = (name?: string | null, alias?: string | null) =>
  name && alias && name !== alias ? `${name}（${alias}）` : (alias ?? '');

/** 应用与密钥（1:1 对齐 prototype/pages/apps.html：配额进度条 + 一次性明文弹窗 + 启停开关） */
export default function Apps() {
  const [apps, setApps] = useState<App[]>([]);
  const [usage, setUsage] = useState<Record<number, { day: number }>>({});
  const [budgetFlags, setBudgetFlags] = useState<Record<number, string>>({});
  const [createOpen, setCreateOpen] = useState(false);
  const [issued, setIssued] = useState<{ appCode: string; keyName: string; owner?: string | null; plaintext: string } | null>(null);
  // 签发密钥表单（密钥名必填 + 路由链路可选绑定）
  const [issueOpen, setIssueOpen] = useState<App | null>(null);
  const [issueForm, setIssueForm] = useState({ name: '', routeId: -1, owner: '', qpm: '', conc: '', daily: '' });
  const [issueErrors, setIssueErrors] = useState<Record<string, string>>({});
  // 抽屉内签发后刷新密钥行
  const [drawerTick, setDrawerTick] = useState(0);
  const [form, setForm] = useState<{ appCode: string; name: string; qpmLimit: string; concurrencyLimit: string; dailyTokenQuota: string; monthlyTokenQuota: string; remark: string; teamId: number | null }>({ appCode: '', name: '', qpmLimit: '60', concurrencyLimit: '10', dailyTokenQuota: '1000000', monthlyTokenQuota: '0', remark: '', teamId: null });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [keyword, setKeyword] = useState('');
  // 标准分页：后端 keyword 检索 + {total, records}（debounce 300ms，关键字变更回第一页）
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  // 密钥工作台抽屉（渐进披露：卡面只显示身份 + 指标 + 计数，密钥治理在抽屉内分页管理）
  const [keysDrawer, setKeysDrawer] = useState<App | null>(null);
  // 路由绑定：启用路由（含链路与策略）+ 渠道/模型映射（链路预览渲染）+ 弹窗状态
  const [routes, setRoutes] = useState<RouteOpt[]>([]);
  const [channels, setChannels] = useState<ChannelLite[]>([]);
  const [modelsByChannel, setModelsByChannel] = useState<Record<number, ModelLite[]>>({});
  const [appRouteModal, setAppRouteModal] = useState<{ appId: number; appCode: string; current: number | null } | null>(null);
  // US1 团队与项目：团队选项（一次拉全量）+ 归属设置弹窗
  const [teams, setTeams] = useState<TeamOpt[]>([]);
  const [teamModal, setTeamModal] = useState<{ appId: number; appCode: string; current: number | null } | null>(null);
  const [teamChoice, setTeamChoice] = useState<number | null>(null);
  // 批 3b US3：审批门槛配置弹窗（即时生效，在途申请不受影响）
  const [approvalModal, setApprovalModal] = useState<App | null>(null);
  const [approvalForm, setApprovalForm] = useState({ keyIssue: false, quotaIncrease: false });
  const [keyRouteModal, setKeyRouteModal] = useState<{ keyId: number; keyName: string; current: number | null; appDefault: RouteOpt | null } | null>(null);
  const [routeChoice, setRouteChoice] = useState<number | null>(null);
  // 悬浮下拉选项时的实时预览路由（null=回落到已选项）；document 级委托兼容 antd 下拉 portal
  const [hoverRouteId, setHoverRouteId] = useState<number | null>(null);
  useEffect(() => {
    const onOver = (e: MouseEvent) => {
      const item = (e.target as HTMLElement).closest?.('.ant-select-item-option') as HTMLElement | null;
      if (!item) return; // antd 下拉 portal 到 body（不在 modal 子树），不按 modal 限定
      const v = item.getAttribute('data-value');
      if (v != null) {
        setHoverRouteId(Number(v));
        return;
      }
      // 该版本 option 无 data-value：按列表索引映射（index 0 = 「未设置/跟随应用默认」，其后依次对应 routes）
      const items = Array.from(document.querySelectorAll('.ant-select-item-option'));
      const idx = items.indexOf(item);
      if (idx <= 0) {
        setHoverRouteId(null);
        return;
      }
      const hit = routes[idx - 1];
      setHoverRouteId(hit ? hit.id : null);
    };
    const onOut = (e: MouseEvent) => {
      const item = (e.target as HTMLElement).closest?.('.ant-select-item-option') as HTMLElement | null;
      if (item && !(e.relatedTarget as HTMLElement | null)?.closest?.('.ant-select-item-option')) {
        setHoverRouteId(null); // 移出选项列表，回落到已选项
      }
    };
    document.addEventListener('mouseover', onOver);
    document.addEventListener('mouseout', onOut);
    return () => {
      document.removeEventListener('mouseover', onOver);
      document.removeEventListener('mouseout', onOut);
    };
  }, [routes]);
  const { pathname } = useLocation();
  // 静态 message/Modal.info 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message, modal } = App.useApp();
  // 路由切换时自动关闭弹窗（避免遮罩挡住侧边栏导航）
  useEffect(() => { setCreateOpen(false); setIssued(null); }, [pathname]);

  useEffect(() => {
    const t = setTimeout(() => { setSearch(keyword.trim()); setPage(1); }, 300);
    return () => clearTimeout(t);
  }, [keyword]);

  const load = async () => {
    const out = await api<{ total: number; records: App[] }>('POST', '/apps/page', { page, size, keyword: search || undefined });
    setApps(out.records);
    setTotal(out.total);
    try {
      const quotas = await api<Array<{ appId: number; dayUsed: number; monUsed: number }>>('POST', '/quota/usage');
      setUsage(Object.fromEntries(quotas.map((q) => [q.appId, { day: q.dayUsed }])));
      const bs = await api<{ items: Array<{ targetType: string; targetId: number; status: string }> }>('POST', '/budgets/status');
      setBudgetFlags(Object.fromEntries((bs.items ?? []).filter((i) => i.targetType === 'APP' && i.status !== 'NONE').map((i) => [i.targetId, i.status])));
    } catch { /* 配额接口异常时静默 */ }
    try {
      const [rs, cs, ts] = await Promise.all([
        fetchAllPages<{ id: number; alias: string; name?: string | null; status: number; maxFailover: number; remark?: string | null; targets: RouteTarget[] }>('/routes/page'),
        fetchAllPages<{ id: number; code: string }>('/channels/page'),
        fetchAllPages<TeamOpt>('/teams/page'),
      ]);
      setRoutes(rs.filter((r) => r.status === 1).map((r) => ({ id: r.id, alias: r.alias, name: r.name, maxFailover: r.maxFailover, remark: r.remark, targets: r.targets })));
      setChannels(cs.map((c) => ({ id: c.id, code: c.code })));
      setTeams(ts);
      const byCh: Record<number, ModelLite[]> = {};
      for (const c of cs) {
        try {
          const ms = await api<ModelLite[]>(`GET`, `/channels/${c.id}/models`);
          byCh[c.id] = ms;
        } catch { byCh[c.id] = []; }
      }
      setModelsByChannel(byCh);
    } catch { /* 路由接口异常时静默 */ }
  };
  useEffect(() => { load(); }, [page, size, search]);

  const createApp = async () => {
    const e: Record<string, string> = {};
    if (!form.appCode.trim()) e.appCode = '请输入应用编码';
    if (!form.name.trim()) e.name = '请输入名称';
    if (Object.keys(e).length) { setErrors(e); return; }
    const defaultTeam = teams.find((t) => t.code === 'default');
    await api('POST', '/apps/create', {
      appCode: form.appCode, name: form.name,
      qpmLimit: +form.qpmLimit, concurrencyLimit: +form.concurrencyLimit,
      dailyTokenQuota: +form.dailyTokenQuota, monthlyTokenQuota: +form.monthlyTokenQuota,
      remark: form.remark,
      teamId: form.teamId ?? defaultTeam?.id ?? null,
    });
    setCreateOpen(false); setErrors({});
    setForm({ appCode: '', name: '', qpmLimit: '60', concurrencyLimit: '10', dailyTokenQuota: '1000000', monthlyTokenQuota: '0', remark: '', teamId: null });
    message.success('项目已创建');
    load();
  };

  const issueKey = (a: App) => {
    // 批 3a US4 功能友好：限额建议值自动带出（项目 QPM ÷ 在用密钥数派生），可改可清空（清空=不设限）
    const n = (a.keyCount ?? 0) + 1;
    const sugQpm = Math.max(1, Math.ceil((a.qpmLimit ?? 60) / n));
    const sugDaily = a.monthlyTokenQuota && a.monthlyTokenQuota > 0 ? Math.max(1000, Math.round(a.monthlyTokenQuota / 30 / n)) : '';
    setIssueForm({ name: '', routeId: -1, owner: '', qpm: String(sugQpm), conc: '', daily: sugDaily ? String(sugDaily) : '' });
    setIssueErrors({});
    setIssueOpen(a);
  };

  const submitIssue = async () => {
    if (!issueOpen) return;
    const name = issueForm.name.trim();
    if (!name) { setIssueErrors({ name: '请输入密钥名' }); message.warning('请填写必填项'); return; }
    const owner = issueForm.owner.trim();
    if (owner.length > 64) { setIssueErrors({ owner: '归属人不超过 64 字符' }); return; }
    const out = await api<{ mode: 'ISSUED' | 'REQUEST'; key?: { plaintext: string; id: number; name: string; keyDisplay: string } | null; requestId?: number | null; message?: string | null }>('POST', '/apps/keys/issue', {
      appId: issueOpen.id,
      name,
      owner: owner || null,
      routeId: issueForm.routeId === -1 ? null : issueForm.routeId,
      qpmLimit: issueForm.qpm.trim() === '' ? null : Number(issueForm.qpm),
      concurrencyLimit: issueForm.conc.trim() === '' ? null : Number(issueForm.conc),
      dailyTokenQuota: issueForm.daily.trim() === '' ? null : Number(issueForm.daily),
    });
    setIssueOpen(null);
    if (out.mode === 'REQUEST') {
      message.info(out.message ?? '已提交接入申请，待审批');
      setIssueOpen(null);
      setDrawerTick((t) => t + 1);
      return;
    }
    setIssued({ appCode: issueOpen.appCode, keyName: name, owner: owner || null, plaintext: out.key?.plaintext ?? '' });
    load();
    setDrawerTick((t) => t + 1); // 抽屉内签发时同步刷新密钥行
  };

  const toggleStatus = async (a: App) => {
    await api('POST', '/apps/update', { id: a.id, status: a.status === 1 ? 0 : 1 });
    message.success(a.status === 1 ? '已停用（配额/限流即时生效）' : '已启用');
    load();
  };

  const toggleKey = async (appId: number, k: KeyRow) => {
    await api('POST', '/keys/status', { keyId: k.id, status: k.status === 1 ? 0 : 1 });
    message.success(k.status === 1 ? '密钥已禁用（≤1s 生效）' : '密钥已启用');
    load();
  };

  const saveAppDefaultRoute = async () => {
    if (!appRouteModal) return;
    await api('POST', '/apps/default-route', { id: appRouteModal.appId, routeId: routeChoice ?? null });
    setAppRouteModal(null);
    message.success(routeChoice ? '默认路由已设置（热生效 ≤5s）' : '默认路由已清除（恢复全局匹配）');
    load();
  };

  const saveApprovalPolicy = async () => {
    if (!approvalModal) return;
    await api('POST', '/apps/approval-policy', { appId: approvalModal.id, keyIssue: approvalForm.keyIssue, quotaIncrease: approvalForm.quotaIncrease });
    setApprovalModal(null);
    const on = [approvalForm.keyIssue && '签发', approvalForm.quotaIncrease && '提额'].filter(Boolean);
    message.success(on.length ? `审批门槛已保存（${on.join('、')}需审批，即时生效）` : '审批门槛已关闭（恢复即时生效）');
    load();
  };

  const saveKeyRoute = async () => {
    if (!keyRouteModal) return;
    await api('POST', '/keys/route', { keyId: keyRouteModal.keyId, routeId: routeChoice ?? null });
    setKeyRouteModal(null);
    message.success(routeChoice ? '密钥路由覆盖已设置（热生效 ≤5s）' : '已清除覆盖（跟随应用默认）');
    load();
  };

  const channelCode = (id: number) => channels.find((c) => c.id === id)?.code ?? `#${id}`;
  const modelName = (id: number) => {
    for (const ms of Object.values(modelsByChannel)) {
      const m = ms.find((x) => x.id === id);
      if (m) return m.modelName;
    }
    return `#${id}`;
  };

  /** 链路预览：完整容灾链（优先级/渠道/模型/降级/停用标记）+ 策略摘要 */
  const chainPreview = (route: RouteOpt) => (
    <div style={{ background: 'var(--bg-surface)', border: '1px solid var(--border)', borderRadius: 10, padding: '10px 12px', marginTop: 10 }}>
      <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginBottom: 8 }}>
        maxFailover={route.maxFailover} · {route.targets.length} 跳{route.remark ? ` · ${route.remark}` : ''}
      </div>
      {route.targets.map((t, i) => (
        <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '2px 0', opacity: t.enabled ? 1 : 0.45 }}>
          <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', width: 28, textAlign: 'right' }}>{t.priority}</span>
          <i className={`fa-solid ${i === 0 ? 'fa-play' : 'fa-arrow-down'}`} style={{ fontSize: 8, color: 'var(--text-muted)', width: 10 }} />
          <span className="mono" style={{ fontSize: 11.5, color: 'var(--text-primary)' }}>
            {channelCode(t.channelId)} <span style={{ color: 'var(--text-muted)' }}>/</span> {modelName(t.modelId)}
          </span>
          {!!t.degraded && <span className="mono" style={{ fontSize: 9, color: 'var(--warning)', background: 'rgba(217,119,6,.1)', borderRadius: 4, padding: '0 5px' }}>DEGRADED</span>}
          {!t.enabled && <span className="mono" style={{ fontSize: 9, color: 'var(--text-muted)', border: '1px solid var(--border)', borderRadius: 4, padding: '0 5px' }}>已停用</span>}
        </div>
      ))}
    </div>
  );

  const genCode = async (a: App) => {
    const samples = await api<Record<string, string>>('GET', `/apps/${a.id}/code-samples`);
    modal.info({
      title: `接入示例 · ${a.appCode}`,
      width: 720,
      content: (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          {Object.entries(samples).map(([lang, code]) => (
            <div key={lang}>
              <div className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', marginBottom: 4 }}>{lang}</div>
              <pre className="mono" style={{ background: 'var(--bg-card)', border: '1px solid var(--border)', borderRadius: 8, padding: 12, fontSize: 11, whiteSpace: 'pre-wrap', color: 'var(--text-secondary)' }}>{code}</pre>
            </div>
          ))}
        </div>
      ),
    });
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 20 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <button className="btn-primary" onClick={() => setCreateOpen(true)} style={primaryBtn}>
          <PlusOutlined style={{ marginRight: 6 }} />新建项目
        </button>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <Input allowClear prefix={<i className="fa-solid fa-magnifying-glass" style={{ color: 'var(--text-muted)' }} />}
            placeholder="搜索应用 / 编码" value={keyword} onChange={(e) => setKeyword(e.target.value)} style={{ width: 224 }} />
          <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>
            <i className="fa-solid fa-shield-halved" style={{ color: 'var(--success)', marginRight: 6 }} />密钥仅签发时展示一次明文
          </span>
        </div>
      </div>

      {apps.map((a, i) => {
        const p = a.dailyTokenQuota > 0 ? Math.min(100, (usage[a.id]?.day ?? 0) / a.dailyTokenQuota * 100) : 0;
        const barColor = p >= 80 ? 'var(--danger)' : p >= 50 ? 'var(--warning)' : 'var(--success)';
        return (
          <div key={a.id} className="gw-card" style={{ overflow: 'hidden', animationDelay: `${i * 60}ms` }}>
            {/* 行 1：身份 + 主操作 */}
            <div style={{ padding: '14px 20px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0 }}>
                <div style={{ width: 38, height: 38, borderRadius: 10, background: 'var(--bg-elevated)', border: '1px solid var(--border)', display: 'grid', placeItems: 'center', flex: 'none' }}>
                  <i className="fa-solid fa-cube" style={{ color: 'var(--primary)' }} />
                </div>
                <div style={{ minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <span style={{ fontWeight: 500, fontSize: 14 }}>{a.name}</span>
                    <code className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 4, padding: '2px 6px' }}>{a.appCode}</code>
                    {a.teamName && (
                      <span className="badge" title={`归属团队：${a.teamName}`} style={{ borderColor: 'rgba(79,70,229,.4)', color: 'var(--primary)', cursor: 'pointer' }}
                        onClick={() => { setTeamChoice(a.teamId ?? null); setTeamModal({ appId: a.id, appCode: a.appCode, current: a.teamId ?? null }); }}>
                        <TeamOutlined style={{ marginRight: 4 }} />{a.teamName}
                      </span>
                    )}
                    <span className="badge" style={{ borderColor: a.status ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: a.status ? 'var(--success)' : 'var(--text-muted)' }}>{a.status ? '启用' : '停用'}</span>
                    {(a.approvalKeyIssue || a.approvalQuotaIncrease) && (
                      <span className="badge" title={`审批门槛：${[a.approvalKeyIssue && '新密钥签发需审批', a.approvalQuotaIncrease && '提额需审批'].filter(Boolean).join('、')}`}
                        style={{ borderColor: 'rgba(217,119,6,.4)', color: 'var(--amber, #D97706)', cursor: 'pointer' }}
                        onClick={() => { setApprovalForm({ keyIssue: !!a.approvalKeyIssue, quotaIncrease: !!a.approvalQuotaIncrease }); setApprovalModal(a); }}>
                        <SafetyCertificateOutlined style={{ marginRight: 3 }} />审批
                      </span>
                    )}
                  </div>
                  <div className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 3, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    QPM {a.qpmLimit} · 并发 {a.concurrencyLimit}{a.remark ? ` · ${a.remark}` : ''}
                  </div>
                </div>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flex: 'none' }}>
                <button className="btn-primary" onClick={() => issueKey(a)} style={{ fontSize: 12, padding: '6px 12px' }}><PlusOutlined style={{ marginRight: 4 }} />签发密钥</button>
                <Dropdown
                  trigger={['click']}
                  menu={{
                    items: [
                      { key: 'route', icon: <ApartmentOutlined />, label: a.defaultRouteAlias ? `默认路由 · ${routeLabel(a.defaultRouteName, a.defaultRouteAlias)}` : '设置默认路由…' },
                      { key: 'team', icon: <TeamOutlined />, label: a.teamName ? `归属团队 · ${a.teamName}` : '设置归属团队…' },
                      { key: 'approval', icon: <SafetyCertificateOutlined />, label: (a.approvalKeyIssue || a.approvalQuotaIncrease) ? '审批门槛 · 已开启' : '审批门槛…' },
                      { key: 'code', icon: <CodeOutlined />, label: '接入示例' },
                    ],
                    onClick: ({ key }) => {
                      if (key === 'code') genCode(a);
                      if (key === 'route') { setRouteChoice(a.defaultRouteId ?? null); setHoverRouteId(null); setAppRouteModal({ appId: a.id, appCode: a.appCode, current: a.defaultRouteId ?? null }); }
                      if (key === 'team') { setTeamChoice(a.teamId ?? null); setTeamModal({ appId: a.id, appCode: a.appCode, current: a.teamId ?? null }); }
                      if (key === 'approval') { setApprovalForm({ keyIssue: !!a.approvalKeyIssue, quotaIncrease: !!a.approvalQuotaIncrease }); setApprovalModal(a); }
                    },
                  }}
                >
                  <button className="btn-ghost" title="更多操作" style={{ fontSize: 12, padding: '6px 9px' }}><MoreOutlined /></button>
                </Dropdown>
                <label onClick={() => toggleStatus(a)} title={a.status ? '停用' : '启用'} style={{ ...switchStyle, background: a.status ? 'rgba(79,70,229,.8)' : 'var(--border-strong)', cursor: 'pointer' }}>
                  <span style={{ ...knobStyle, left: a.status ? 18 : 2 }} />
                </label>
              </div>
            </div>
            {/* 行 2：指标摘要 + 密钥展开钮 */}
            <div style={{ padding: '0 20px 14px', display: 'flex', alignItems: 'center', gap: 16 }}>
              <div style={{ flex: 1, minWidth: 160, maxWidth: 380 }}>
                <div style={{ height: 6, borderRadius: 4, background: 'var(--bg-elevated)', overflow: 'hidden' }}>
                  <div style={{ height: '100%', width: `${p}%`, background: barColor, borderRadius: 4, transition: 'width .3s ease' }} />
                </div>
              </div>
              <span className="mono" style={{ fontSize: 11, color: p >= 80 ? 'var(--danger)' : 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                {a.dailyTokenQuota > 0 ? `日 ${p.toFixed(1)}% · ${a.dailyTokenQuota.toLocaleString()}` : '日配额 不限'}
              </span>
              <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                今日 <span style={{ color: 'var(--text-primary)' }}>{(usage[a.id]?.day ?? 0).toLocaleString()}</span> tokens
              </span>
              <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                月 {a.monthlyTokenQuota > 0 ? a.monthlyTokenQuota.toLocaleString() : '不限'}
              </span>
              {budgetFlags[a.id] && (
                <span title="项目月度预算状态（总览/预算签同源）"><BudgetLamp status={budgetFlags[a.id]} /></span>
              )}
              {a.defaultRouteAlias && (
                <span className="mono" style={{ fontSize: 10, color: 'var(--primary)', background: 'var(--brand-light)', border: '1px solid var(--brand-border)', borderRadius: 5, padding: '1px 7px', whiteSpace: 'nowrap' }}>
                  默认链 {routeLabel(a.defaultRouteName, a.defaultRouteAlias)}
                </span>
              )}
              <button
                className="btn-ghost"
                onClick={() => setKeysDrawer(a)}
                title="打开密钥工作台"
                style={{ fontSize: 11, padding: '4px 10px', marginLeft: 'auto', display: 'inline-flex', alignItems: 'center', gap: 6 }}
              >
                <i className="fa-solid fa-key" style={{ color: 'var(--text-muted)' }} />密钥 {a.keyCount ?? 0}
                <DownOutlined style={{ fontSize: 9 }} />
              </button>
            </div>
          </div>
        );
      })}

      {apps.length === 0 && (
        <div className="gw-card fade-up">
          <EmptyState icon="fa-cube" title="无匹配应用" hint={search ? `关键字「${search}」没有命中任何项目或编码` : '点击右上角「新建项目」开始接入'} />
        </div>
      )}

      <div className="gw-card">
        <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      <Modal open={createOpen} title="新建项目" onCancel={() => { setCreateOpen(false); setErrors({}); }} onOk={createApp} okText="创建" cancelText="取消" okButtonProps={{ style: { background: 'rgba(79,70,229,.2)', borderColor: 'rgba(79,70,229,.4)' } }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
          <Field label="应用编码" en="app_code" required error={errors.appCode}>
            <Input value={form.appCode} onChange={(e) => setForm({ ...form, appCode: e.target.value })} placeholder="my-app" className="mono" status={errors.appCode ? 'error' : undefined} />
          </Field>
          <Field label="名称" en="name" required error={errors.name}>
            <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="我的应用" status={errors.name ? 'error' : undefined} />
          </Field>
          <Field label="限流 QPM" en="qpm_limit" hint="每分钟最大请求数">
            <InputNumber style={{ width: '100%' }} min={0} value={+form.qpmLimit} onChange={(v) => setForm({ ...form, qpmLimit: String(v ?? 0) })} className="mono" />
          </Field>
          <Field label="并发上限" en="concurrency_limit" hint="同时处理的最大请求数">
            <InputNumber style={{ width: '100%' }} min={0} value={+form.concurrencyLimit} onChange={(v) => setForm({ ...form, concurrencyLimit: String(v ?? 0) })} className="mono" />
          </Field>
          <Field label="日 Token 配额" en="daily_token_quota" hint="0 = 不限">
            <InputNumber style={{ width: '100%' }} min={0} step={10000} value={+form.dailyTokenQuota} onChange={(v) => setForm({ ...form, dailyTokenQuota: String(v ?? 0) })} className="mono" />
          </Field>
          <Field label="月 Token 配额" en="monthly_token_quota" hint="0 = 不限">
            <InputNumber style={{ width: '100%' }} min={0} step={100000} value={+form.monthlyTokenQuota} onChange={(v) => setForm({ ...form, monthlyTokenQuota: String(v ?? 0) })} className="mono" />
          </Field>
          <div style={{ gridColumn: '1 / -1' }}>
            <Field label="归属团队" en="team" hint="缺省归入默认团队，可后续调整">
              <Select
                style={{ width: '100%' }}
                value={form.teamId ?? teams.find((t) => t.code === 'default')?.id ?? -1}
                onChange={(v) => setForm({ ...form, teamId: v === -1 ? null : v })}
                options={[{ value: -1, label: '不归属（NULL）' }, ...teams.map((t) => ({ value: t.id, label: `${t.name}（${t.code}）` }))]}
              />
            </Field>
          </div>
          <div style={{ gridColumn: '1 / -1' }}>
            <Field label="备注" en="remark">
              <Input value={form.remark} onChange={(e) => setForm({ ...form, remark: e.target.value })} placeholder="用途说明" />
            </Field>
          </div>
        </div>
      </Modal>

      {/* 签发密钥表单：密钥名必填 + 路由链路可选绑定 */}
      <Modal open={!!issueOpen} title={<span>签发密钥 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{issueOpen?.appCode}</span></span>}
        onCancel={() => setIssueOpen(null)} onOk={submitIssue} okText="签发" cancelText="取消" okButtonProps={{ className: 'btn-primary', style: { fontSize: 12, padding: '6px 14px' } }} width={460}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          <Field label="密钥名" en="name" required error={issueErrors.name} hint="建议以「人名 / 用途」命名，便于审计追溯">
            <Input value={issueForm.name} onChange={(e) => { setIssueForm({ ...issueForm, name: e.target.value }); setIssueErrors({}); }}
              placeholder="如：客服机器人-生产" status={issueErrors.name ? 'error' : undefined} />
          </Field>
          <Field label="归属人" en="owner" error={issueErrors.owner} hint="以密钥代表个人身份：人名 / 工号 / 邮箱前缀（签发后不可修改）">
            <Input value={issueForm.owner} onChange={(e) => { setIssueForm({ ...issueForm, owner: e.target.value }); setIssueErrors({}); }}
              placeholder="如 zhang.wei / 张伟" status={issueErrors.owner ? 'error' : undefined} />
          </Field>
          <div style={{ display: 'flex', gap: 10 }}>
            <Field label="限额 QPM" en="qpm_limit" hint="清空=不设限">
              <Input value={issueForm.qpm} onChange={(e) => setIssueForm({ ...issueForm, qpm: e.target.value })} placeholder="不设限" />
            </Field>
            <Field label="并发" en="concurrency_limit" hint="清空=不设限">
              <Input value={issueForm.conc} onChange={(e) => setIssueForm({ ...issueForm, conc: e.target.value })} placeholder="不设限" />
            </Field>
            <Field label="日 token" en="daily_token_quota" hint="清空=不设限">
              <Input value={issueForm.daily} onChange={(e) => setIssueForm({ ...issueForm, daily: e.target.value })} placeholder="不设限" />
            </Field>
          </div>
          <Field label="路由链路" en="route_id" hint="悬浮或选择路由可实时预览链路；该密钥的调用优先走此链路（覆盖应用默认），不选则跟随应用默认">
            {(() => {
              // 与绑定弹窗同款实时预览：悬浮选项即切换，未悬浮回落到已选值
              const pid = hoverRouteId ?? (issueForm.routeId === -1 ? null : issueForm.routeId);
              const chosen = routes.find((r) => r.id === pid);
              return chosen ? chainPreview(chosen) : null;
            })()}
            <Select style={{ width: '100%' }} value={issueForm.routeId}
              onChange={(v) => { setIssueForm({ ...issueForm, routeId: v }); setHoverRouteId(null); }}
              onDropdownVisibleChange={(o) => { if (!o) setHoverRouteId(null); }}
              options={[{ value: -1, label: '跟随应用默认（暂不绑定）' },
                ...routes.map((r) => ({
                  value: r.id,
                  label: (
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                      <span>{r.name && r.name !== r.alias ? <>{r.name}&nbsp;<span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.alias}</span></> : r.alias}</span>
                      <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.targets.length} 跳 · mf{r.maxFailover}</span>
                    </div>
                  ),
                }))]} />
          </Field>
          <p style={{ fontSize: 11, color: 'var(--text-muted)', margin: 0 }}>
            签发后明文仅展示一次；路由绑定可随时在密钥工作台「改绑」。
          </p>
        </div>
      </Modal>

            <Modal open={!!issued} title={<span>签发成功 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{issued?.appCode} / {issued?.keyName}</span></span>} onCancel={() => setIssued(null)} footer={null} width={520}>
        <div style={{ fontSize: 12, color: 'var(--danger)', background: 'rgba(225,29,72,.1)', border: '1px solid rgba(225,29,72,.3)', borderRadius: 8, padding: '8px 12px', marginBottom: 16 }}>
          <i className="fa-solid fa-triangle-exclamation" style={{ marginRight: 6 }} />明文仅此一次展示，关闭后无法再查看——请立即复制保存。
        </div>
        <div className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', marginBottom: 12 }}>
          名称 <span style={{ color: 'var(--text-primary)' }}>{issued?.keyName}</span>
          {issued?.owner ? <> · 归属 <span style={{ color: 'var(--text-primary)' }}>{issued.owner}</span></> : null}
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 8, padding: 12 }}>
          <KeyOutlined style={{ color: 'var(--warning)' }} />
          <code className="mono" style={{ flex: 1, fontSize: 12, userSelect: 'all' }}>{issued?.plaintext}</code>
          <button className="btn-primary" onClick={() => { navigator.clipboard?.writeText(issued?.plaintext ?? ''); message.success('已复制'); }} style={primaryBtnSmall}>
            <CopyOutlined style={{ marginRight: 4 }} />复制
          </button>
        </div>
      </Modal>
      <KeysDrawer
        app={keysDrawer ? { id: keysDrawer.id, appCode: keysDrawer.appCode, name: keysDrawer.name, status: keysDrawer.status } : { id: 0, appCode: '', name: '', status: 1 }}
        routes={routes.map((r) => ({ id: r.id, alias: r.alias }))}
        open={!!keysDrawer}
        onClose={() => setKeysDrawer(null)}
        onIssue={(a) => { const src = keysDrawer!; issueKey({ ...src, ...a }); }}
        onBind={(k) => { setRouteChoice(k.routeId ?? null); setKeyRouteModal({ keyId: k.id, keyName: k.name, current: k.routeId ?? null, appDefault: routes.find((r) => r.id === k.routeId) ?? null }); }}
        onChanged={load}
        refreshTick={drawerTick}
      />

      <Modal open={!!appRouteModal} title={<span>默认路由 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{appRouteModal?.appCode}</span></span>}
        onCancel={() => setAppRouteModal(null)} onOk={saveAppDefaultRoute} okText="保存" cancelText="取消" okButtonProps={{ className: 'btn-primary', style: { fontSize: 12, padding: '6px 14px' } }} width={460}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, fontSize: 12, color: 'var(--text-secondary)' }}>
          <p style={{ margin: 0, fontSize: 12 }}>该应用下所有未单独绑定路由的 API Key，调用时优先走此链路；请求其他别名时仍走全局匹配。悬浮或选择路由可实时预览链路。</p>
          {(() => {
            const pid = hoverRouteId ?? routeChoice;
            const chosen = routes.find((r) => r.id === pid);
            if (chosen) return chainPreview(chosen);
            return (
              <div style={{ background: 'var(--bg-surface)', border: '1px solid var(--border)', borderRadius: 10, padding: '10px 12px', marginBottom: 10, fontSize: 11.5, color: 'var(--text-muted)' }}>
                未设置默认链——该应用调用将按全局 alias 匹配（现状行为）。
              </div>
            );
          })()}
          <Select
            style={{ width: '100%' }}
            value={routeChoice ?? -1}
            onChange={(v) => { setRouteChoice(v === -1 ? null : v); setHoverRouteId(null); }}
            onDropdownVisibleChange={(o) => { if (!o) setHoverRouteId(null); }}
            options={[{ value: -1, label: '未设置（跟随全局 alias 匹配）' },
              ...routes.map((r) => ({
                value: r.id,
                label: (
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                    <span>{r.name && r.name !== r.alias ? <>{r.name}&nbsp;<span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.alias}</span></> : r.alias}</span>
                    <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.targets.length} 跳 · mf{r.maxFailover}</span>
                  </div>
                ),
              }))]}
          />
        </div>
      </Modal>

      <Modal open={!!teamModal} title={<span>归属团队 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{teamModal?.appCode}</span></span>}
        onCancel={() => setTeamModal(null)} onOk={async () => {
          if (!teamModal) return;
          await api('POST', '/apps/update', { id: teamModal.appId, teamId: teamChoice });
          message.success('归属团队已更新');
          setTeamModal(null);
          load();
        }} okText="保存" cancelText="取消" okButtonProps={{ className: 'btn-primary', style: { fontSize: 12, padding: '6px 14px' } }} width={420}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, fontSize: 12, color: 'var(--text-secondary)' }}>
          <p style={{ margin: 0, fontSize: 12 }}>项目归属唯一团队；预算与统计（批 3）将按团队汇总。停用团队下的项目仍可调用。</p>
          <Select
            style={{ width: '100%' }}
            value={teamChoice ?? -1}
            onChange={(v) => setTeamChoice(v === -1 ? null : v)}
            options={[{ value: -1, label: '不归属（NULL）' }, ...teams.map((t) => ({ value: t.id, label: `${t.name}（${t.code}）`, disabled: t.status !== 1 }))]}
          />
        </div>
      </Modal>

      <Modal open={!!keyRouteModal} title={<span>路由覆盖 · <span className="mono" style={{ color: 'var(--primary)', fontSize: 13 }}>{keyRouteModal?.keyName}</span></span>}
        onCancel={() => setKeyRouteModal(null)} onOk={saveKeyRoute} okText="保存" cancelText="取消" okButtonProps={{ className: 'btn-primary', style: { fontSize: 12, padding: '6px 14px' } }} width={460}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, fontSize: 12, color: 'var(--text-secondary)' }}>
          <p style={{ margin: 0, fontSize: 12 }}>优先级最高：该 Key 的调用优先走此链路（覆盖应用默认）；清除后跟随应用默认。悬浮或选择路由可实时预览链路。</p>
          {(() => {
            const pid = hoverRouteId ?? routeChoice;
            const chosen = routes.find((r) => r.id === pid);
            if (chosen) return chainPreview(chosen);
            if (keyRouteModal?.appDefault) return (
              <div style={{ marginBottom: 10 }}>
                <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginBottom: 4 }}>跟随应用默认链：</div>
                {chainPreview(keyRouteModal.appDefault)}
              </div>
            );
            return (
              <div style={{ background: 'var(--bg-surface)', border: '1px solid var(--border)', borderRadius: 10, padding: '10px 12px', marginBottom: 10, fontSize: 11.5, color: 'var(--text-muted)' }}>
                该应用未设置默认链——此 Key 的调用将按全局 alias 匹配。
              </div>
            );
          })()}
          <Select
            style={{ width: '100%' }}
            value={routeChoice ?? -1}
            onChange={(v) => { setRouteChoice(v === -1 ? null : v); setHoverRouteId(null); }}
            onDropdownVisibleChange={(o) => { if (!o) setHoverRouteId(null); }}
            options={[{ value: -1, label: '跟随应用默认' },
              ...routes.map((r) => ({
                value: r.id,
                label: (
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                    <span>{r.name && r.name !== r.alias ? <>{r.name}&nbsp;<span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.alias}</span></> : r.alias}</span>
                    <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{r.targets.length} 跳 · mf{r.maxFailover}</span>
                  </div>
                ),
              }))]}
          />
        </div>
      </Modal>

      {/* 批 3b US3：审批门槛（即时生效；在途申请不受影响；默认关=存量行为不变） */}
      <Modal open={!!approvalModal} title={`审批门槛 · ${approvalModal?.name ?? ''}`} width={480}
        onCancel={() => setApprovalModal(null)} onOk={saveApprovalPolicy} okText="保存" cancelText="取消">
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 12, color: 'var(--text-secondary)' }}>
            <input type="checkbox" checked={approvalForm.keyIssue} onChange={(e) => setApprovalForm({ ...approvalForm, keyIssue: e.target.checked })} />
            新密钥签发需审批（approval_key_issue）
          </label>
          <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: -6 }}>
            开启后成员在门户/管理台签发密钥将转为「接入申请」，审批通过后由申请人一次性领取明文；管理员路径同样受限。
          </div>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 12, color: 'var(--text-secondary)' }}>
            <input type="checkbox" checked={approvalForm.quotaIncrease} onChange={(e) => setApprovalForm({ ...approvalForm, quotaIncrease: e.target.checked })} />
            提额需审批（approval_quota_increase）
          </label>
          <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: -6 }}>
            开启后成员提交「提额申请」（月/日配额、预算上调），批准即自动生效；现值为不限的字段不适用提额。
          </div>
          <div style={{ padding: '8px 12px', borderRadius: 8, fontSize: 12, background: 'var(--bg-surface)', border: '1px solid var(--border)', color: 'var(--text-muted)' }}>
            <i className="fa-solid fa-circle-info" style={{ marginRight: 6 }} />
            门槛变更即时生效，不影响在途申请单；默认关闭时签发/编辑配额保持即时生效（存量行为不变）。
          </div>
        </div>
      </Modal>
    </div>
  );
}

const primaryBtn: React.CSSProperties = { fontSize: 13, padding: '8px 14px' };
const primaryBtnSmall: React.CSSProperties = { ...primaryBtn, fontSize: 11, padding: '6px 10px' };
const ghostBtn: React.CSSProperties = { fontSize: 13, padding: '8px 14px' };
const switchStyle: React.CSSProperties = { width: 34, height: 18, borderRadius: 10, position: 'relative', display: 'inline-block' };
const knobStyle: React.CSSProperties = { position: 'absolute', top: 2, width: 14, height: 14, borderRadius: '50%', background: '#fff', transition: 'left .15s ease' };
