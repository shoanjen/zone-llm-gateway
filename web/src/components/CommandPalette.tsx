import { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { Input } from 'antd';
import { useAuth } from '../stores/auth';

/** 全局命令面板（⌘K / Ctrl+K 唤起）：菜单跳转 + 快捷动作，Linear/OpenRouter 式标配交互 */
const COMMANDS: Array<{ icon: string; label: string; hint: string; path?: string; action?: 'logout' }> = [
  { icon: 'fa-gauge-high', label: '总览', hint: 'Dashboard', path: '/dashboard' },
  { icon: 'fa-key', label: '应用与密钥', hint: 'Apps · 签发/管理 API Key', path: '/apps' },
  { icon: 'fa-server', label: '渠道与模型', hint: 'Channels · 上游渠道/模型/探测', path: '/channels' },
  { icon: 'fa-building', label: '厂商管理', hint: 'Providers · 厂商主数据', path: '/providers' },
  { icon: 'fa-diagram-project', label: '路由管理', hint: 'Routes · 别名与容灾链', path: '/routes' },
  { icon: 'fa-clock-rotate-left', label: '调用日志', hint: 'Logs · 检索/详情/重放', path: '/logs' },
  { icon: 'fa-chart-pie', label: '用量统计', hint: 'Stats · tokens/成本/成功率', path: '/stats' },
  { icon: 'fa-terminal', label: 'Playground', hint: '调试台 · 在线发起对话', path: '/playground' },
  { icon: 'fa-bell', label: '告警与审计', hint: 'Alerts · 通知与操作审计', path: '/alerts' },
  { icon: 'fa-right-from-bracket', label: '退出登录', hint: 'Logout', action: 'logout' },
];

export default function CommandPalette() {
  const [open, setOpen] = useState(false);
  const [kw, setKw] = useState('');
  const [sel, setSel] = useState(0);
  const inputRef = useRef<any>(null);
  const navigate = useNavigate();
  const { logout } = useAuth();

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setOpen((v) => !v);
      }
      if (e.key === 'Escape') setOpen(false);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  useEffect(() => {
    if (open) { setKw(''); setSel(0); setTimeout(() => inputRef.current?.focus({ cursor: 'end' }), 60); }
  }, [open]);

  const hits = useMemo(() => {
    const k = kw.trim().toLowerCase();
    if (!k) return COMMANDS;
    return COMMANDS.filter((c) => `${c.label}${c.hint}`.toLowerCase().includes(k));
  }, [kw]);

  const run = (i: number) => {
    const c = hits[i];
    if (!c) return;
    setOpen(false);
    if (c.action === 'logout') { logout(); navigate('/login'); return; }
    if (c.path) navigate(c.path);
  };

  return createPortal(
    open && (
      <div style={{ position: 'fixed', inset: 0, zIndex: 100 }}>
        {/* 遮罩（zone 式：半透明 + 轻模糊） */}
        <div
          onClick={() => setOpen(false)}
          style={{ position: 'absolute', inset: 0, background: 'rgba(15, 23, 42, .45)', backdropFilter: 'blur(2px)', animation: 'fade-up .12s ease both' }}
        />
        {/* 面板 */}
        <div
          onKeyDown={(e) => {
            if (e.key === 'ArrowDown') { e.preventDefault(); setSel((v) => Math.min(v + 1, hits.length - 1)); }
            if (e.key === 'ArrowUp') { e.preventDefault(); setSel((v) => Math.max(v - 1, 0)); }
            if (e.key === 'Enter') { e.preventDefault(); run(sel); }
          }}
          style={{
            position: 'absolute', top: 120, left: '50%', transform: 'translateX(-50%)',
            width: 520, maxWidth: '92vw', background: '#fff', borderRadius: 16,
            boxShadow: 'var(--shadow-pop)', overflow: 'hidden',
            animation: 'fade-up .18s ease both',
          }}
        >
          <div style={{ padding: '14px 16px 10px', borderBottom: '1px solid var(--border)' }}>
            <Input
              ref={inputRef}
              size="large"
              variant="borderless"
              placeholder="搜索页面或操作…（↑↓ 选择，Enter 跳转）"
              value={kw}
              onChange={(e) => { setKw(e.target.value); setSel(0); }}
              style={{ fontSize: 14, padding: 0 }}
            />
          </div>
          <div style={{ maxHeight: 360, overflowY: 'auto', padding: '6px 8px 8px' }}>
            {hits.map((c, i) => (
              <div
                key={c.label}
                onMouseEnter={() => setSel(i)}
                onClick={() => run(i)}
                style={{
                  display: 'flex', alignItems: 'center', gap: 12,
                  padding: '9px 12px', borderRadius: 10, cursor: 'pointer',
                  background: i === sel ? 'var(--brand-light)' : 'transparent',
                  transition: 'background .12s ease',
                }}
              >
                <span style={{
                  width: 30, height: 30, borderRadius: 9, flex: 'none',
                  display: 'grid', placeItems: 'center', fontSize: 13,
                  background: i === sel ? 'rgba(79,70,229,.12)' : 'var(--bg-surface)',
                  color: i === sel ? 'var(--brand)' : 'var(--text-secondary)',
                }}>
                  <i className={`fa-solid ${c.icon}`} />
                </span>
                <span style={{ flex: 1, minWidth: 0 }}>
                  <span style={{ display: 'block', fontSize: 13.5, fontWeight: 500, color: 'var(--text-primary)' }}>{c.label}</span>
                  <span style={{ display: 'block', fontSize: 11.5, color: 'var(--text-muted)' }}>{c.hint}</span>
                </span>
                {i === sel && <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>↵</span>}
              </div>
            ))}
            {hits.length === 0 && (
              <div style={{ padding: '28px 0', textAlign: 'center', fontSize: 12.5, color: 'var(--text-muted)' }}>
                没有匹配「{kw}」的页面或操作
              </div>
            )}
          </div>
          <div style={{ padding: '8px 16px', borderTop: '1px solid var(--border)', background: 'var(--bg-elevated)', display: 'flex', gap: 14, fontSize: 11, color: 'var(--text-muted)' }}>
            <span><kbd className="mono">↑↓</kbd> 选择</span>
            <span><kbd className="mono">↵</kbd> 跳转</span>
            <span><kbd className="mono">esc</kbd> 关闭</span>
          </div>
        </div>
      </div>
    ),
    document.body,
  );
}
