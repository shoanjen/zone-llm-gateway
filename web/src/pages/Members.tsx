import { useEffect, useState } from 'react';
import { Modal, Input, Select, App, Tag } from 'antd';
import {
  UserOutlined, PlusOutlined, UserDeleteOutlined, TeamOutlined,
  SwapOutlined, KeyOutlined, LinkOutlined, UserSwitchOutlined,
} from '@ant-design/icons';
import Field from '../components/Field';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

/**
 * 成员与团队（1:1 对齐 prototype/pages/members.html）：成员/团队双 Tab；
 * 停用确认明示级联计数；一人多团队全量保存；移交/重置（一次性口令）/绑定解绑登录身份。
 */

interface TeamRef { teamId: number; teamName: string; teamRole: string; }
interface MemberRow {
  id: number; username: string; name: string; phone?: string | null; email?: string | null;
  globalRole: string; status: number; source: string; lastLoginAt?: string | null;
  keyCount: number; teams: TeamRef[];
}
interface TeamRow {
  id: number; code: string; name: string; status: number; source: string;
  memberCount: number; projectCount: number;
}
interface IdentityRef { id: number; source: string; externalId: string; displayName?: string | null; }
interface MemberUsage { memberId: number; name: string; requestCount: number; successCount: number; totalTokens: number; cost: number; ratio: number | null; }
interface KeyUsage { keyId: number; keyName: string; maskedPrefix: string | null; appName: string | null; todayTokens: number; cost: number; totalTokens: number; requestCount: number; qpmLimit?: number | null; concurrencyLimit?: number | null; dailyTokenQuota?: number | null; status: number | null; }

const openUsage = async (m: MemberRow, setUsageModal: (v: { name: string; summary: MemberUsage; keys: KeyUsage[]; loading: boolean } | null) => void) => {
  setUsageModal({ name: m.name, summary: null as unknown as MemberUsage, keys: [], loading: true });
  try {
    const d = await api<{ usageSummary: MemberUsage; keys: KeyUsage[] }>('POST', '/members/detail', { id: m.id });
    setUsageModal({ name: m.name, summary: d.usageSummary, keys: d.keys ?? [], loading: false });
  } catch {
    setUsageModal(null);
  }
};

const ROLE_LABEL: Record<string, string> = {
  PLATFORM_ADMIN: '平台管理员', MEMBER: '普通成员', READ_ONLY: '只读',
  TEAM_ADMIN: '团队管理员',
};
const SOURCE_LABEL: Record<string, string> = {
  LOCAL: '本地', FEISHU: '飞书', WECOM: '企微', DINGTALK: '钉钉', SYNC: '同步',
};

function roleTag(role: string) {
  const color = role === 'PLATFORM_ADMIN' ? 'purple' : role === 'READ_ONLY' ? 'cyan'
    : role === 'TEAM_ADMIN' ? 'orange' : 'default';
  return <Tag color={color} style={{ marginInlineEnd: 0, fontSize: 11 }}>{ROLE_LABEL[role] ?? role}</Tag>;
}

export default function Members() {
  const { message, modal } = App.useApp();
  const [tab, setTab] = useState<'members' | 'teams'>('members');
  const [members, setMembers] = useState<MemberRow[]>([]);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [search, setSearch] = useState('');
  const [teams, setTeams] = useState<TeamRow[]>([]);

  // 新建成员
  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState({ username: '', name: '', password: '', phone: '', email: '', globalRole: 'MEMBER', teamIds: [] as number[] });
  // 停用确认（带密钥计数）
  const [disabling, setDisabling] = useState<MemberRow | null>(null);
  // 团队归属
  const [teamsModal, setTeamsModal] = useState<MemberRow | null>(null);
  const [teamChoice, setTeamChoice] = useState<{ teamId: number; teamRole: string }[]>([]);
  // 移交 / 重置
  const [transferModal, setTransferModal] = useState<MemberRow | null>(null);
  const [transferTo, setTransferTo] = useState<number | null>(null);
  const [resetModal, setResetModal] = useState<MemberRow | null>(null);
  const [resetPassword, setResetPassword] = useState('');
  const [resetIssued, setResetIssued] = useState<string | null>(null);
  // 绑定身份
  const [usageModal, setUsageModal] = useState<{ name: string; summary: MemberUsage; keys: KeyUsage[]; loading: boolean } | null>(null);
  const [bindModal, setBindModal] = useState<MemberRow | null>(null);
  const [bindForm, setBindForm] = useState({ source: 'FEISHU', externalId: '', displayName: '' });
  // 团队 Tab：新建/编辑团队 + 成员角色
  const [teamModal, setTeamModal] = useState<{ mode: 'create' | 'edit'; id?: number; code: string; name: string } | null>(null);
  const [roleModal, setRoleModal] = useState<TeamRow | null>(null);
  const [roleMemberId, setRoleMemberId] = useState<number | null>(null);
  const [roleValue, setRoleValue] = useState('MEMBER');

  const load = async () => {
    const out = await api<{ total: number; records: MemberRow[] }>('POST', '/members/page', { page, size, keyword: search || undefined });
    setMembers(out.records);
    setTotal(out.total);
    try {
      setTeams(await fetchAllPages<TeamRow>('/teams/page'));
    } catch { /* 团队接口异常静默 */ }
  };
  useEffect(() => { load(); }, [page, size, search]);

  const createMember = async () => {
    if (!form.username.trim() || !form.name.trim() || !form.password) {
      message.warning('请填写必填项（账号/姓名/初始密码）');
      return;
    }
    await api('POST', '/members/create', {
      username: form.username, name: form.name, password: form.password,
      phone: form.phone || null, email: form.email || null,
      globalRole: form.globalRole,
    });
    if (form.teamIds.length) {
      const created = await api<{ total: number; records: MemberRow[] }>('POST', '/members/page', { page: 1, size: 1, keyword: form.username });
      const id = created.records[0]?.id;
      if (id) {
        await api('POST', '/members/teams', { id, memberships: form.teamIds.map((teamId) => ({ teamId, teamRole: 'MEMBER' })) });
      }
    }
    setCreateOpen(false);
    setForm({ username: '', name: '', password: '', phone: '', email: '', globalRole: 'MEMBER', teamIds: [] });
    message.success('成员已创建');
    load();
  };

  const confirmDisable = async () => {
    if (!disabling) return;
    await api('POST', '/members/status', { id: disabling.id, status: 0 });
    message.success('成员已停用（密钥级联停用、会话已吊销）');
    setDisabling(null);
    load();
  };

  const enableMember = async (m: MemberRow) => {
    await api('POST', '/members/status', { id: m.id, status: 1 });
    message.success('成员已启用（密钥不自动恢复，需逐把启用）');
    load();
  };

  const saveTeams = async () => {
    if (!teamsModal) return;
    await api('POST', '/members/teams', { id: teamsModal.id, memberships: teamChoice });
    message.success('团队归属已更新');
    setTeamsModal(null);
    load();
  };

  const submitTransfer = async () => {
    if (!transferModal || !transferTo) {
      message.warning('请选择接收成员');
      return;
    }
    const res = await api<{ transferred: number }>('POST', '/members/transfer-keys', { fromMemberId: transferModal.id, toMemberId: transferTo });
    message.success(`已移交 ${res.transferred} 把密钥（历史用量保留原归属）`);
    setTransferModal(null);
    load();
  };

  const submitReset = async () => {
    if (!resetModal) return;
    const res = await api<{ id: number; generatedPassword?: string | null }>('POST', '/members/reset-password',
      { id: resetModal.id, newPassword: resetPassword || null });
    setResetIssued(res.generatedPassword ?? null);
    message.success('密码已重置（该成员会话已全部吊销）');
    load();
  };

  const submitBind = async () => {
    if (!bindModal || !bindForm.externalId.trim()) {
      message.warning('请填写外部用户 id');
      return;
    }
    await api('POST', '/members/identities/bind', {
      memberId: bindModal.id, source: bindForm.source,
      externalId: bindForm.externalId, displayName: bindForm.displayName || null,
    });
    message.success('登录身份已绑定');
    setBindModal(null);
    load();
  };

  const saveTeam = async () => {
    if (!teamModal) return;
    if (teamModal.mode === 'create') {
      await api('POST', '/teams/create', { code: teamModal.code, name: teamModal.name });
      message.success('团队已创建');
    } else {
      await api('POST', '/teams/update', { id: teamModal.id, name: teamModal.name });
      message.success('团队已更新（同步团队改名会被下次同步覆盖）');
    }
    setTeamModal(null);
    load();
  };

  const saveRole = async () => {
    if (!roleModal || !roleMemberId) {
      message.warning('请选择成员');
      return;
    }
    await api('POST', '/teams/set-member-role', { teamId: roleModal.id, memberId: roleMemberId, teamRole: roleValue });
    message.success('团队内角色已更新');
    setRoleModal(null);
    load();
  };

  const deleteTeam = async (t: TeamRow) => {
    modal.confirm({
      title: `删除团队 · ${t.name}（${t.code}）`,
      content: '有项目或有成员的团队将被拒绝删除；默认团队不可删除。',
      okText: '删除',
      okButtonProps: { danger: true },
      onOk: async () => {
        await api('POST', '/teams/delete', { id: t.id });
        message.success('团队已删除');
        load();
      },
    });
  };

  const memberName = (id: number | null) => {
    const m = members.find((x) => x.id === id);
    return m ? `${m.name}（${m.username}）` : `成员 #${id}`;
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div className="tabs" style={{ display: 'flex', gap: 6 }}>
          <button className="btn" onClick={() => setTab('members')}
            style={tab === 'members' ? { background: 'rgba(79,70,229,.1)', color: 'var(--primary)', borderColor: 'rgba(79,70,229,.3)' } : {}}>
            成员
          </button>
          <button className="btn" onClick={() => setTab('teams')}
            style={tab === 'teams' ? { background: 'rgba(79,70,229,.1)', color: 'var(--primary)', borderColor: 'rgba(79,70,229,.3)' } : {}}>
            团队
          </button>
        </div>
        <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
          <Input allowClear placeholder="搜索姓名 / 账号 / 手机号 / 邮箱" value={search}
            onChange={(e) => setSearch(e.target.value)} style={{ width: 240 }} />
          <button className="btn-primary" onClick={() => setCreateOpen(true)}>
            <UserOutlined style={{ marginRight: 6 }} />新建成员
          </button>
        </div>
      </div>

      {tab === 'members' && (
        <div className="gw-card" style={{ overflowX: 'auto' }}>
          <table style={{ minWidth: 980 }}>
            <thead>
              <tr>
                {['状态', '姓名', '账号', '手机号', '邮箱', '全局角色', '团队', '来源', '最近登录', '密钥', '操作'].map((h) => (
                  <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {members.map((m) => (
                <tr key={m.id}>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                    <span className="badge" title={m.status ? '启用' : '停用'}
                      style={{ borderColor: m.status ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: m.status ? 'var(--success)' : 'var(--text-muted)' }}>
                      <span className="dot" style={{ display: 'inline-block', width: 7, height: 7, borderRadius: 7, marginRight: 6, background: m.status ? 'var(--success)' : 'var(--text-muted)' }} />
                      {m.status ? '启用' : '停用'}
                    </span>
                  </td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontWeight: 500 }}>{m.name}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{m.username}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{m.phone ?? '—'}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{m.email ?? '—'}</td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>{roleTag(m.globalRole)}</td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                    {(m.teams ?? []).length === 0 ? <span style={{ color: 'var(--text-muted)', fontSize: 11 }}>—</span>
                      : m.teams.map((t) => (
                        <span key={t.teamId} className="badge" style={{ marginRight: 4, borderColor: 'var(--border)', color: 'var(--text-secondary)' }}
                          title={`${t.teamName} · ${ROLE_LABEL[t.teamRole] ?? t.teamRole}`}>
                          <TeamOutlined style={{ marginRight: 3 }} />{t.teamName}
                        </span>
                      ))}
                  </td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)' }}>{SOURCE_LABEL[m.source] ?? m.source}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{m.lastLoginAt ? m.lastLoginAt.slice(5, 16).replace('T', ' ') : '—'}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{m.keyCount}</td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                    {m.status ? (
                      <button className="btn-ghost" title="停用（其名下密钥将同步停用、会话将被踢下线）"
                        onClick={() => { setDisabling(m); }} style={{ fontSize: 12, padding: '4px 8px' }}>
                        <UserDeleteOutlined />
                      </button>
                    ) : (
                      <button className="btn-ghost" title="启用（密钥不自动恢复）"
                        onClick={() => enableMember(m)} style={{ fontSize: 12, padding: '4px 8px', color: 'var(--success)' }}>
                        <UserSwitchOutlined />
                      </button>
                    )}
                    <button className="btn-ghost" title="团队归属"
                      onClick={() => { setTeamsModal(m); setTeamChoice((m.teams ?? []).map((t) => ({ teamId: t.teamId, teamRole: t.teamRole }))); }}
                      style={{ fontSize: 12, padding: '4px 8px' }}>
                      <TeamOutlined />
                    </button>
                    <button className="btn-ghost" title="移交密钥"
                      onClick={() => { setTransferModal(m); setTransferTo(null); }} style={{ fontSize: 12, padding: '4px 8px' }}>
                      <SwapOutlined />
                    </button>
                    <button className="btn-ghost" title="重置密码（生成口令一次性展示）"
                      onClick={() => { setResetModal(m); setResetIssued(null); setResetPassword(''); }} style={{ fontSize: 12, padding: '4px 8px' }}>
                      <KeyOutlined />
                    </button>
                    <button className="btn-ghost" title="用量汇总（本月跨密钥合计）"
                      onClick={() => openUsage(m, setUsageModal)} style={{ fontSize: 12, padding: '4px 8px' }}>
                      <i className="fa-solid fa-chart-simple" />
                    </button>
                    <button className="btn-ghost" title="绑定登录身份"
                      onClick={() => { setBindModal(m); setBindForm({ source: 'FEISHU', externalId: '', displayName: '' }); }} style={{ fontSize: 12, padding: '4px 8px' }}>
                      <LinkOutlined />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {members.length === 0 && (
            <EmptyState icon="fa-users" title={search ? '无匹配成员' : '尚无成员'} hint={search ? `关键字「${search}」没有命中任何成员` : '点击右上角「新建成员」开始接入'} />
          )}
          <Pager page={page} size={size} total={total} onChange={(p, s) => { setPage(p); setSize(s); }} />
        </div>
      )}

      {tab === 'teams' && (
        <div className="gw-card" style={{ overflowX: 'auto' }}>
          <table style={{ minWidth: 720 }}>
            <thead>
              <tr>
                {['状态', '团队名称', '编码', '来源', '成员数', '项目数', '操作'].map((h) => (
                  <th key={h} style={{ textAlign: 'left', padding: '10px 14px', fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, borderBottom: '1px solid var(--border)' }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {teams.map((t) => (
                <tr key={t.id}>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)' }}>
                    <span className="badge" style={{ borderColor: t.status ? 'rgba(5,150,105,.4)' : 'rgba(100,116,139,.4)', color: t.status ? 'var(--success)' : 'var(--text-muted)' }}>{t.status ? '启用' : '停用'}</span>
                  </td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontWeight: 500 }}>{t.name}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{t.code}</td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 11, color: 'var(--text-muted)' }}>{SOURCE_LABEL[t.source] ?? t.source}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{t.memberCount}</td>
                  <td className="mono" style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', fontSize: 12 }}>{t.projectCount}</td>
                  <td style={{ padding: '11px 14px', borderBottom: '1px solid var(--border)', whiteSpace: 'nowrap' }}>
                    <button className="btn-ghost" title="成员角色" onClick={() => { setRoleModal(t); setRoleMemberId(null); setRoleValue('MEMBER'); }}
                      style={{ fontSize: 12, padding: '4px 8px' }}><UserSwitchOutlined /></button>
                    <button className="btn-ghost" title="编辑团队" onClick={() => setTeamModal({ mode: 'edit', id: t.id, code: t.code, name: t.name })}
                      style={{ fontSize: 12, padding: '4px 8px' }}>编辑</button>
                    <button className="btn-ghost" title={t.code === 'default' ? '默认团队不可删除' : '删除团队（有项目或成员时拒绝）'}
                      onClick={() => deleteTeam(t)} disabled={t.code === 'default'}
                      style={{ fontSize: 12, padding: '4px 8px', color: 'var(--danger)' }}>删除</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div style={{ padding: '10px 14px' }}>
            <button className="btn-primary" onClick={() => setTeamModal({ mode: 'create', code: '', name: '' })}>
              <PlusOutlined style={{ marginRight: 6 }} />新建团队
            </button>
          </div>
        </div>
      )}

      {/* 新建成员 */}
      <Modal open={createOpen} title="新建成员" onCancel={() => setCreateOpen(false)} onOk={createMember} okText="创建" cancelText="取消" width={520}
        okButtonProps={{ className: 'btn-primary' }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
          <Field label="登录账号" en="username" required>
            <Input value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} placeholder="alice" className="mono" />
          </Field>
          <Field label="姓名" en="name" required>
            <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="爱丽丝" />
          </Field>
          <Field label="初始密码" en="password" required hint="明文仅此处输入，落库为 BCrypt（8–72 字节）">
            <Input.Password value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} placeholder="8–72 字节" />
          </Field>
          <Field label="全局角色" en="global_role" hint="团队管理员在团队归属里按团队设置">
            <Select value={form.globalRole} onChange={(v) => setForm({ ...form, globalRole: v })}
              options={[{ value: 'MEMBER', label: '普通成员' }, { value: 'PLATFORM_ADMIN', label: '平台管理员' }, { value: 'READ_ONLY', label: '只读（财务/审计）' }]} />
          </Field>
          <Field label="手机号" en="phone" hint="唯一；账号合并识别键">
            <Input value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} placeholder="13800000001" className="mono" />
          </Field>
          <Field label="邮箱" en="email" hint="唯一；账号合并识别键">
            <Input value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} placeholder="alice@corp.dev" className="mono" />
          </Field>
          <div style={{ gridColumn: '1 / -1' }}>
            <Field label="团队归属" en="teams" hint="一人可属多团队；后续可在行内调整">
              <Select mode="multiple" placeholder="选择团队（可空）" value={form.teamIds}
                onChange={(v) => setForm({ ...form, teamIds: v })}
                options={teams.map((t) => ({ value: t.id, label: `${t.name}（${t.code}）` }))} />
            </Field>
          </div>
        </div>
      </Modal>

      {/* 停用确认 */}
      <Modal open={!!disabling} title={`停用成员 · ${disabling?.name ?? ''}（${disabling?.username ?? ''}）`}
        onCancel={() => setDisabling(null)} onOk={confirmDisable} okText="确认停用" cancelText="取消" width={460}
        okButtonProps={{ danger: true }}>
        <div className="warn-strip" style={{ background: 'rgba(217,119,6,.08)', border: '1px solid rgba(217,119,6,.3)', color: 'var(--warning, #D97706)', borderRadius: 8, padding: '8px 12px', fontSize: 12 }}>
          其名下 <b>{disabling?.keyCount ?? 0}</b> 把密钥将<b>同步停用</b>；进行中的控制台会话将被<b>踢下线</b>（秒级生效）。
          重新启用成员后密钥<b>不会自动恢复</b>，需逐把手动启用。
        </div>
      </Modal>

      {/* 团队归属 */}
      <Modal open={!!teamsModal} title={`团队归属 · ${teamsModal?.name ?? ''}（${teamsModal?.username ?? ''}）`}
        onCancel={() => setTeamsModal(null)} onOk={saveTeams} okText="保存" cancelText="取消" width={460}
        okButtonProps={{ className: 'btn-primary' }}>
        {(teamsModal?.teams ?? []).map((t) => (
          <Field key={t.teamId} label={t.teamName} hint="团队内角色">
            <Select value={t.teamRole} style={{ width: '100%' }}
              options={[{ value: 'MEMBER', label: '普通成员' }, { value: 'TEAM_ADMIN', label: '团队管理员' }]} disabled />
          </Field>
        ))}
        <Field label="新增归属" hint="全量保存（先删后插）；团队管理员仅能管理其所属团队">
          <Select mode="multiple" placeholder="追加团队（选后保存）" style={{ width: '100%' }}
            value={teamChoice.map((t) => t.teamId)}
            onChange={(ids) => setTeamChoice(ids.map((id) => ({
              teamId: id,
              teamRole: teamChoice.find((c) => c.teamId === id)?.teamRole ?? 'MEMBER',
            })))}
            options={teams.map((t) => ({ value: t.id, label: `${t.name}（${t.code}）` }))} />
        </Field>
      </Modal>

      {/* 移交密钥 */}
      <Modal open={!!transferModal} title={`移交密钥 · ${transferModal?.name ?? ''}（${transferModal?.username ?? ''}）`}
        onCancel={() => setTransferModal(null)} onOk={submitTransfer} okText="确认移交" cancelText="取消" width={460}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="接收成员" en="toMemberId" hint={`其名下 ${transferModal?.keyCount ?? 0} 把密钥全部移交；历史用量记录保留在原成员名下`}>
          <Select style={{ width: '100%' }} value={transferTo} onChange={setTransferTo}
            placeholder="选择接收成员"
            options={members.filter((m) => m.id !== transferModal?.id && m.status === 1)
              .map((m) => ({ value: m.id, label: `${m.name}（${m.username}）` }))} />
        </Field>
      </Modal>

      {/* 重置密码 */}
      <Modal open={!!resetModal} title={`重置密码 · ${resetModal?.name ?? ''}（${resetModal?.username ?? ''}）`}
        onCancel={() => setResetModal(null)} onOk={submitReset} okText="确认重置" cancelText="取消" width={460}
        okButtonProps={{ className: 'btn-primary' }}>
        {resetIssued && (
          <div className="ok-strip" style={{ background: 'rgba(5,150,105,.08)', border: '1px solid rgba(5,150,105,.3)', color: 'var(--success)', borderRadius: 8, padding: '8px 12px', fontSize: 12, marginBottom: 10 }}>
            已生成：<b className="mono">{resetIssued}</b>（仅展示一次，请立即转交成员本人）
          </div>
        )}
        <Field label="新密码" en="newPassword" hint="留空=自动生成随机口令；重置后该成员全部会话吊销（强制重新登录）">
          <Input.Password value={resetPassword} onChange={(e) => setResetPassword(e.target.value)} placeholder="留空=自动生成" />
        </Field>
      </Modal>

      {/* 用量汇总（批 3a US4 成员跨密钥合计） */}
      <Modal open={!!usageModal} title={`用量汇总 · ${usageModal?.name ?? ''}（本月）`} onCancel={() => setUsageModal(null)} footer={null} width={640}>
        {usageModal && !usageModal.loading && (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginBottom: 12 }}>
              <div className="gw-card" style={{ padding: '10px 14px', background: 'var(--bg-surface)' }}>
                <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>本月成本（跨其全部密钥合计）</div>
                <div className="mono" style={{ fontSize: 18, fontWeight: 600 }}>¥{(usageModal.summary?.cost ?? 0).toFixed(2)}</div>
              </div>
              <div className="gw-card" style={{ padding: '10px 14px', background: 'var(--bg-surface)' }}>
                <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>本月 tokens / 调用</div>
                <div className="mono" style={{ fontSize: 18, fontWeight: 600 }}>{(usageModal.summary?.totalTokens ?? 0).toLocaleString()}
                  <span style={{ fontSize: 11, color: 'var(--text-muted)', fontWeight: 400 }}> · {(usageModal.summary?.requestCount ?? 0).toLocaleString()} 次</span></div>
              </div>
            </div>
            <table style={{ width: '100%', fontSize: 12 }}>
              <thead><tr>{['密钥', '项目', '今日 tokens', '限额', '本月成本'].map((h) => (
                <th key={h} style={{ textAlign: 'left', padding: '8px 10px', fontSize: 11, color: 'var(--text-muted)', borderBottom: '1px solid var(--border)' }}>{h}</th>))}</tr></thead>
              <tbody>
                {usageModal.keys.map((k) => (
                  <tr key={k.keyId}>
                    <td style={{ padding: '9px 10px', borderBottom: '1px solid var(--border)' }}>{k.keyName}</td>
                    <td className="mono" style={{ padding: '9px 10px', borderBottom: '1px solid var(--border)', fontSize: 11 }}>{k.appName ?? '—'}</td>
                    <td className="mono" style={{ padding: '9px 10px', borderBottom: '1px solid var(--border)' }}>{k.todayTokens.toLocaleString()}</td>
                    <td className="mono" style={{ padding: '9px 10px', borderBottom: '1px solid var(--border)' }}>
                      {k.qpmLimit || k.concurrencyLimit || k.dailyTokenQuota
                        ? `${k.qpmLimit ?? '—'}/${k.concurrencyLimit ?? '—'}/${k.dailyTokenQuota ? Math.round(k.dailyTokenQuota / 1000) + 'k' : '—'}`
                        : <span style={{ color: 'var(--text-muted)' }}>不设限</span>}
                    </td>
                    <td className="mono" style={{ padding: '9px 10px', borderBottom: '1px solid var(--border)' }}>¥{(k.cost ?? 0).toFixed(2)}</td>
                  </tr>
                ))}
                {usageModal.keys.length === 0 && (
                  <tr><td colSpan={5} style={{ padding: '24px', textAlign: 'center', color: 'var(--text-muted)' }}>该成员名下暂无密钥用量</td></tr>
                )}
              </tbody>
            </table>
            <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 10 }}>
              成员级不另设强制总闸（密钥限额独立判定）；此为跨密钥汇总视图，管理员可查任意成员同款。
            </div>
          </>
        )}
      </Modal>

      {/* 绑定登录身份 */}
      <Modal open={!!bindModal} title={`绑定登录身份 · ${bindModal?.name ?? ''}（${bindModal?.username ?? ''}）`}
        onCancel={() => setBindModal(null)} onOk={submitBind} okText="绑定" cancelText="取消" width={460}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="身份源" en="source">
          <Select style={{ width: '100%' }} value={bindForm.source}
            onChange={(v) => setBindForm({ ...bindForm, source: v })}
            options={[{ value: 'FEISHU', label: '飞书' }, { value: 'WECOM', label: '企业微信' }, { value: 'DINGTALK', label: '钉钉' }]} />
        </Field>
        <Field label="外部用户 id" en="external_id" required hint="被其他成员占用的外部身份将拒绝绑定">
          <Input className="mono" value={bindForm.externalId} onChange={(e) => setBindForm({ ...bindForm, externalId: e.target.value })} placeholder="ou_1234567890abcdef" />
        </Field>
        <Field label="外部侧姓名" en="display_name">
          <Input value={bindForm.displayName} onChange={(e) => setBindForm({ ...bindForm, displayName: e.target.value })} placeholder="快照（可空）" />
        </Field>
      </Modal>

      {/* 新建/编辑团队 */}
      <Modal open={!!teamModal} title={teamModal?.mode === 'create' ? '新建团队' : `编辑团队 · ${teamModal?.name ?? ''}`}
        onCancel={() => setTeamModal(null)} onOk={saveTeam} okText="保存" cancelText="取消" width={440}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="团队编码" en="code" required hint={teamModal?.mode === 'create' ? '创建后不可变' : '编码不可变'}>
          <Input className="mono" value={teamModal?.code ?? ''} disabled={teamModal?.mode === 'edit'}
            onChange={(e) => teamModal && setTeamModal({ ...teamModal, code: e.target.value })} placeholder="data-team" />
        </Field>
        <Field label="团队名称" en="name" required hint={teamModal?.mode === 'edit' ? '同步团队改名会被下次同步覆盖' : undefined}>
          <Input value={teamModal?.name ?? ''} onChange={(e) => teamModal && setTeamModal({ ...teamModal, name: e.target.value })} placeholder="数据组" />
        </Field>
      </Modal>

      {/* 团队成员角色 */}
      <Modal open={!!roleModal} title={`成员角色 · ${roleModal?.name ?? ''}（${roleModal?.code ?? ''}）`}
        onCancel={() => setRoleModal(null)} onOk={saveRole} okText="保存" cancelText="取消" width={440}
        okButtonProps={{ className: 'btn-primary' }}>
        <Field label="成员" required>
          <Select style={{ width: '100%' }} value={roleMemberId} onChange={setRoleMemberId} placeholder="选择成员"
            options={members.map((m) => ({ value: m.id, label: memberName(m.id) }))} />
        </Field>
        <Field label="团队内角色" en="team_role" hint="团队管理员：仅管理本团队的项目与密钥">
          <Select style={{ width: '100%' }} value={roleValue} onChange={setRoleValue}
            options={[{ value: 'MEMBER', label: '普通成员' }, { value: 'TEAM_ADMIN', label: '团队管理员' }]} />
        </Field>
      </Modal>
    </div>
  );
}
