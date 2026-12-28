import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { Tooltip } from 'antd';
import {
  GaugeHigh, KeySolid, Server, Building, DiagramProject, ChartPie, ClipboardCheck, ShieldHalved,
  Terminal, RightFromBracket, Bolt, UserGroup, IdCard,
} from './Icons';
import CommandPalette from './CommandPalette';
import { useAuth } from '../stores/auth';
import api from '../api/client';

/** 全站壳：深色侧边栏（品牌光晕 + 分组导航）+ 白色毛玻璃顶栏 + ⌘K 命令面板（对齐 zone-api-gateway 风格） */
export default function Shell() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const { username, logout } = useAuth();
  const crumb = pathname.startsWith('/') ? pathname.slice(1) : pathname;
  const titleMap: Record<string, string> = {
    dashboard: 'Dashboard', apps: 'Apps', channels: 'Channels', providers: 'Providers', routes: 'Routes',
    stats: 'Stats', playground: 'Playground', members: 'Members', 'identity-sources': 'Identity Sources', audit: 'Audit',
  };
  const zhMap: Record<string, string> = {
    dashboard: '总览', apps: '应用与密钥', channels: '渠道与模型', providers: '厂商管理', routes: '路由管理',
    stats: '用量统计', playground: 'Playground', members: '成员与团队', 'identity-sources': '身份源', audit: '操作审计',
  };

  // 分组导航（调用日志/告警与审计两页退役，检索与审计追溯跳平台 Grafana）
  // US3 菜单可见性：/auth/me 画像驱动（角色矩阵 contracts/frontend.md）
  const me = useAuth((s) => s.me);
  const setMe = useAuth((s) => s.setMe);
  const token = useAuth((s) => s.token);
  useEffect(() => {
    if (!token || me) return;
    api<{ uid: number; username: string; name?: string | null; globalRole?: string | null; teams?: Array<{ teamId: number; teamName: string; teamRole: string }> }>('GET', '/auth/me')
      .then(setMe)
      .catch(() => { /* 会话失效由拦截器跳登录 */ });
  }, [token, me, setMe]);
  const role = me?.globalRole ?? null;
  const isTeamAdmin = role === 'MEMBER' && (me?.teams ?? []).some((t) => t.teamRole === 'TEAM_ADMIN');
  const visible = (roles: string[]) => {
    if (!role) return true; // 画像未达前不闪藏
    if (roles.includes(role)) return true;
    return role === 'MEMBER' && isTeamAdmin && roles.includes('TEAM_ADMIN');
  };
  // 批 3b US4：待批徽标（30s 轮询，0 不显示；仅审批台可见角色拉取）
  const canSeeApprovals = visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'READ_ONLY']);
  const [pendingCount, setPendingCount] = useState(0);
  useEffect(() => {
    if (!token || !canSeeApprovals) { setPendingCount(0); return; }
    let stop = false;
    const tick = () => api<{ count: number }>('POST', '/approvals/pending-count', {})
      .then((r) => { if (!stop) setPendingCount(r.count ?? 0); })
      .catch(() => { /* 会话失效由拦截器处理 */ });
    tick();
    const timer = setInterval(tick, 30_000);
    return () => { stop = true; clearInterval(timer); };
  }, [token, canSeeApprovals]);

  const groups: Array<{ group: string; items: Array<{ to: string; icon: JSX.Element; label: string; show?: boolean }> }> = [
    { group: '', items: [{ to: '/dashboard', icon: <GaugeHigh />, label: '总览' }] },
    {
      group: '资源管理',
      items: [
        { to: '/apps', icon: <KeySolid />, label: '项目与密钥', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'READ_ONLY']) },
        { to: '/channels', icon: <Server />, label: '渠道与模型', show: visible(['PLATFORM_ADMIN', 'READ_ONLY']) },
        { to: '/providers', icon: <Building />, label: '厂商管理', show: visible(['PLATFORM_ADMIN', 'READ_ONLY']) },
        { to: '/routes', icon: <DiagramProject />, label: '路由管理', show: visible(['PLATFORM_ADMIN', 'READ_ONLY']) },
        { to: '/members', icon: <UserGroup />, label: '成员与团队', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN']) },
        { to: '/identity-sources', icon: <IdCard />, label: '身份源', show: visible(['PLATFORM_ADMIN']) },
        { to: '/portal', icon: <Bolt />, label: '自助门户', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'MEMBER']) },
      ],
    },
    {
      group: '可观测',
      items: [
        { to: '/stats', icon: <ChartPie />, label: '用量统计', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'READ_ONLY']) },
        { to: '/approvals', icon: <ClipboardCheck />, label: '准入审批', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'READ_ONLY']) },
        { to: '/audit', icon: <ShieldHalved />, label: '操作审计', show: visible(['PLATFORM_ADMIN', 'READ_ONLY']) },
        { to: '/playground', icon: <Terminal />, label: 'Playground', show: visible(['PLATFORM_ADMIN', 'TEAM_ADMIN', 'MEMBER']) },
      ],
    },
  ];

  return (
    <div style={{ minHeight: '100vh' }}>
      <aside
        style={{
          width: 220, flexShrink: 0, position: 'fixed', left: 0, top: 0, bottom: 0, zIndex: 30,
          background: 'var(--sidebar)',
          backgroundImage: 'radial-gradient(1200px 500px at -200px -200px, rgba(79,70,229,.28), transparent 60%)',
          display: 'flex', flexDirection: 'column', color: '#CBD5E1',
        }}
      >
        <div className="fade-up" style={{ padding: '20px 20px 16px', display: 'flex', alignItems: 'center', gap: 12 }}>
          <div style={{
            width: 40, height: 40, borderRadius: 12, flex: 'none', display: 'grid', placeItems: 'center',
            background: 'linear-gradient(135deg, #4F46E5, #7C3AED)',
            boxShadow: '0 4px 14px rgba(79,70,229,.45)',
          }}><Bolt /></div>
          <div>
            <div style={{ color: '#fff', fontWeight: 700, fontSize: 15, lineHeight: '18px', letterSpacing: '.2px' }}>
              Zone <span style={{ color: '#A5B4FC' }}>LLM</span>
            </div>
            <div className="mono" style={{ fontSize: 10, color: '#64748B', letterSpacing: 1 }}>GATEWAY</div>
          </div>
        </div>
        <nav style={{ flex: 1, paddingTop: 2, overflowY: 'auto' }} className="fade-up">
          {groups.map((g) => (
            <div key={g.group || '_root'}>
              {g.group && (
                <div style={{ fontSize: 11, color: '#64748B', letterSpacing: 2, fontWeight: 600, padding: '14px 20px 6px' }}>
                  {g.group}
                </div>
              )}
              {g.items.filter((it) => it.show !== false).map((it) => (
                <NavLink
                  key={it.to}
                  to={it.to}
                  className={`menu-item${pathname === it.to ? ' active' : ''}`}
                >
                  {it.icon}
                  {it.label}
                  {it.to === '/approvals' && pendingCount > 0 && (
                    <span className="mono" title={`待批申请 ${pendingCount} 单`}
                      style={{
                        marginLeft: 'auto', fontSize: 10, fontWeight: 700, lineHeight: '16px', minWidth: 16,
                        padding: '0 5px', borderRadius: 8, textAlign: 'center',
                        background: 'rgba(217,119,6,.18)', border: '1px solid rgba(217,119,6,.45)', color: '#FBBF24',
                      }}>
                      {pendingCount > 99 ? '99+' : pendingCount}
                    </span>
                  )}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        <div style={{ padding: '14px 16px 16px', borderTop: '1px solid rgba(148,163,184,.12)' }}>
          <div
            onClick={() => window.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', metaKey: true }))}
            style={{
              display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, color: '#94A3B8', cursor: 'pointer',
              background: 'rgba(148,163,184,.08)', border: '1px solid rgba(148,163,184,.14)',
              borderRadius: 10, padding: '8px 12px', marginBottom: 12,
            }}
            title="全局搜索（⌘K）"
          >
            <i className="fa-solid fa-magnifying-glass" style={{ fontSize: 11 }} />
            <span style={{ flex: 1 }}>搜索或跳转…</span>
            <kbd className="mono" style={{ fontSize: 10, color: '#A5B4FC', background: 'rgba(148,163,184,.12)', borderRadius: 5, padding: '1px 6px' }}>⌘K</kbd>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{
              width: 34, height: 34, borderRadius: '50%', flex: 'none', display: 'grid', placeItems: 'center',
              background: 'linear-gradient(135deg, #6366F1, #8B5CF6)', color: '#fff', fontSize: 13, fontWeight: 600,
            }}>{(username || 'A').charAt(0).toUpperCase()}</div>
            <div style={{ flex: 1, lineHeight: 1.3 }}>
              <b style={{ display: 'block', color: '#E2E8F0', fontSize: 13 }}>{username || 'admin'}</b>
              <span style={{ fontSize: 11, color: '#64748B' }}>管理员</span>
            </div>
            <Tooltip title="退出登录">
              <a onClick={async () => { try { await api('POST', '/auth/logout'); } catch { /* 已失效也继续清理 */ } logout(); navigate('/login'); }} style={{ color: '#64748B', padding: 6, borderRadius: 8, transition: '.16s' }}
                onMouseEnter={(e) => { e.currentTarget.style.color = '#F43F5E'; e.currentTarget.style.background = 'rgba(244,63,94,.12)'; }}
                onMouseLeave={(e) => { e.currentTarget.style.color = '#64748B'; e.currentTarget.style.background = 'none'; }}>
                <RightFromBracket />
              </a>
            </Tooltip>
          </div>
        </div>
      </aside>

      <main style={{ marginLeft: 220, minWidth: 0, paddingTop: 64 }}>
        <div style={{
          height: 64, position: 'fixed', top: 0, left: 220, right: 0, zIndex: 20,
          background: 'rgba(255,255,255,.85)', backdropFilter: 'blur(12px)',
          borderBottom: '1px solid var(--border)',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 28px',
        }}>
          <div style={{ lineHeight: 1.25 }}>
            <div style={{ fontSize: 15, fontWeight: 700, letterSpacing: '.2px', color: 'var(--text-primary)' }}>{zhMap[crumb] || crumb}</div>
            <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: -2 }}>{titleMap[crumb] || ''}</div>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <span className="env-pill">dev</span>
            <span className="mono" style={{ fontSize: 12, color: 'var(--text-secondary)' }}>server :8215</span>
          </div>
        </div>
        <div style={{ padding: '24px 28px 40px' }} className="fade-up">
          <Outlet />
        </div>
      </main>

      <CommandPalette />
    </div>
  );
}
