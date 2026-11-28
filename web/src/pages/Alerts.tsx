import { useEffect, useState } from 'react';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

interface Notification {
  id: number; level: string; type: string; title: string; content: string;
  resourceType?: string; resourceId?: string; readStatus: number; createdAt: string;
}
interface Audit {
  id: number; username: string; action: string; resourceType: string; resourceId?: string;
  beforeJson?: string; afterJson?: string; ip?: string; createdAt: string;
}

const lvStyle = (level: string) =>
  level === 'critical' ? { border: 'rgba(225,29,72,.4)', color: 'var(--danger)', bg: 'rgba(225,29,72,.1)' }
  : level === 'warning' ? { border: 'rgba(217,119,6,.4)', color: 'var(--warning)', bg: 'rgba(217,119,6,.1)' }
  : { border: 'rgba(96,165,250,.4)', color: 'var(--info)', bg: 'rgba(96,165,250,.1)' };
const lvIcon = (level: string) => (level === 'critical' ? 'fa-triangle-exclamation' : level === 'warning' ? 'fa-gauge-circle-bell' : 'fa-circle-info');

/** 告警与审计（1:1 对齐 prototype/pages/alerts.html：通知中心红点/已读 + 审计快照 diff） */
export default function Alerts() {
  const [notifs, setNotifs] = useState<Notification[]>([]);
  const [unread, setUnread] = useState(0);
  const [audits, setAudits] = useState<Audit[]>([]);

  const load = async () => {
    const n = await api<{ records: Notification[]; unread: number }>('POST', '/notifications/page', { limit: 50 });
    setNotifs(n.records);
    setUnread(n.unread);
    const page = await api<{ records: Audit[] }>('POST', '/audit/page', { size: 20 });
    setAudits(page.records);
  };
  useEffect(() => { load(); }, []);

  const markRead = async (id: number) => {
    await api('POST', '/notifications/read', { id });
    load();
  };
  const markAll = async () => {
    await api('POST', '/notifications/read-all');
    load();
  };

  const pretty = (s?: string) => {
    if (!s) return null;
    try { return JSON.stringify(JSON.parse(s), null, 1).slice(0, 200); } catch { return s.slice(0, 200); }
  };

  return (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 20 }}>
      {/* 通知中心 */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>通知中心 <span className="mono" style={{ fontSize: 12, color: 'var(--danger)', marginLeft: 6 }}>{unread} 未读</span></h3>
          <button className="btn-ghost" onClick={markAll} style={ghostBtn}><i className="fa-solid fa-check-double" style={{ marginRight: 6 }} />全部已读</button>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {notifs.map((n, i) => {
            const lv = lvStyle(n.level);
            return (
              <div key={n.id} className={`gw-card fade-up${n.readStatus ? '' : ' unread'}`} onClick={() => !n.readStatus && markRead(n.id)}
                style={{ padding: '12px 16px', display: 'flex', gap: 12, alignItems: 'flex-start', animationDelay: `${i * 50}ms`, cursor: n.readStatus ? 'default' : 'pointer', opacity: n.readStatus ? .6 : 1 }}>
                <div style={{ width: 32, height: 32, borderRadius: 8, display: 'grid', placeItems: 'center', border: `1px solid ${lv.border}`, background: lv.bg, flex: 'none' }}>
                  <i className={`fa-solid ${lvIcon(n.level)}`} style={{ fontSize: 12, color: lv.color }} />
                </div>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <span style={{ fontSize: 13, fontWeight: 500 }}>{n.title}</span>
                    {!n.readStatus && <span style={{ width: 6, height: 6, borderRadius: '50%', background: 'var(--danger)', display: 'inline-block' }} />}
                    <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginLeft: 'auto' }}>{String(n.createdAt).slice(11, 19)}</span>
                  </div>
                  <p style={{ fontSize: 12, color: 'var(--text-secondary)', margin: '4px 0 0', lineHeight: '20px' }}>{n.content}</p>
                  <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginTop: 6 }}>
                    <i className="fa-solid fa-crosshairs" style={{ marginRight: 4 }} />{n.resourceType}/{n.resourceId}
                  </div>
                </div>
              </div>
            );
          })}
          {notifs.length === 0 && <EmptyState icon="fa-bell" title="暂无通知" hint="渠道熔断、错误率越限等告警会在这里出现" />}
        </div>
        <p className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', margin: 0 }}>
          <i className="fa-solid fa-gears" style={{ marginRight: 4 }} />规则：渠道连续失败 / 402 余额耗尽 / 配额用量≥80% / 5min 错误率超阈值 · 去重窗 10min
        </p>
      </div>

      {/* 审计日志 */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
        <h3 style={{ fontSize: 14, fontWeight: 500, margin: 0 }}>管理操作审计 <span className="mono" style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 6 }}>保留 1 年</span></h3>
        <div className="gw-card" style={{ overflow: 'hidden' }}>
          {audits.map((a, i) => (
            <div key={a.id} className="fade-up" style={{ padding: '12px 16px', borderBottom: i < audits.length - 1 ? '1px solid var(--border)' : 'none', animationDelay: `${i * 50}ms` }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, flexWrap: 'wrap' }}>
                <span className="mono" style={{ color: 'var(--text-muted)' }}>{String(a.createdAt).slice(11, 19)}</span>
                <span style={{ color: 'var(--text-secondary)' }}>{a.username}</span>
                <code className="mono" style={{ fontSize: 11, color: 'var(--primary)', background: 'rgba(79,70,229,.1)', border: '1px solid rgba(79,70,229,.25)', borderRadius: 4, padding: '2px 6px' }}>{a.action}</code>
                <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginLeft: 'auto' }}>{a.resourceType}/{a.resourceId}</span>
              </div>
              {(pretty(a.beforeJson) || pretty(a.afterJson)) && (
                <div style={{ marginTop: 8, display: 'flex', flexDirection: 'column', gap: 4, fontSize: 10 }} className="mono">
                  {pretty(a.beforeJson) && <div className="diff-old" style={{ borderRadius: 4, padding: '4px 8px', color: 'rgba(225,29,72,.9)', whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>- {pretty(a.beforeJson)}</div>}
                  {pretty(a.afterJson) && <div className="diff-new" style={{ borderRadius: 4, padding: '4px 8px', color: 'rgba(5,150,105,.9)', whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>+ {pretty(a.afterJson)}</div>}
                </div>
              )}
            </div>
          ))}
          {audits.length === 0 && <EmptyState icon="fa-clipboard-list" title="暂无审计记录" hint="管理操作（创建/更新/删除）会记录在这里，保留 1 年" />}
        </div>
      </div>
    </div>
  );
}

const ghostBtn: React.CSSProperties = { fontSize: 12, padding: '6px 12px' };
