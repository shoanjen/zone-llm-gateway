import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { App } from 'antd';
import { EyeOutlined, EyeInvisibleOutlined } from '@ant-design/icons';
import api from '../api/client';
import { useAuth } from '../stores/auth';

/**
 * 登录页（1:1 对齐 prototype/pages/login.html，审美基准 zone-api-gateway LoginView）：
 * 深色网格+光斑背景 · 玻璃分屏（左品牌叙事/右表单）· 渐变主按钮 · 错误抖动 + 锁定倒计时 · 企业身份源按钮。
 */
const SOURCE_LABEL: Record<string, string> = { FEISHU: '飞书', WECOM: '企业微信', DINGTALK: '钉钉' };
export default function Login() {
  // 静态 message 不继承 ConfigProvider 主题，须用 App 实例
  const { message } = App.useApp();
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('admin123'); // dev 种子账号默认值（生产应移除）
  const [showPwd, setShowPwd] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [lockSec, setLockSec] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [sources, setSources] = useState<Array<{ type: string; authorizeUrl: string }>>([]);
  const login = useAuth((s) => s.login);
  const setMe = useAuth((s) => s.setMe);
  const navigate = useNavigate();

  // US7 已启用身份源（免登录态）：有 authorizeUrl 才渲染外部登录按钮
  useEffect(() => {
    api<Array<{ type: string; enabled: boolean; authorizeUrl: string }>>('GET', '/auth/identity-sources')
      .then((list) => setSources((list ?? []).filter((s) => s.enabled && s.authorizeUrl).map((s) => ({ type: s.type, authorizeUrl: s.authorizeUrl }))))
      .catch(() => { /* 无身份源=仅本地登录 */ });
  }, []);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setErr(null);
    try {
      const data = await api<{ token: string; username: string }>('POST', '/auth/login', { username, password });
      login(data.token, data.username);
      try {
        setMe(await api('GET', '/auth/me'));
      } catch { /* 画像拉取失败不阻断登录 */ }
      message.success('登录成功');
      navigate('/dashboard');
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : '登录失败';
      const m = /(\d+)\s*秒后重试/.exec(msg);
      if (m) {
        setLockSec(parseInt(m[1], 10));
        const t = setInterval(() => setLockSec((s) => {
          if (s === null || s <= 1) { clearInterval(t); return null; }
          return s - 1;
        }), 1000);
      } else {
        setErr(msg);
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="login-bg" style={{ position: 'fixed', inset: 0, background: '#070B14', color: '#E2E8F0', overflow: 'auto' }}>
      <style>{`
        .login-bg-grid {
          background-image: linear-gradient(rgba(148,163,184,.055) 1px, transparent 1px),
            linear-gradient(90deg, rgba(148,163,184,.055) 1px, transparent 1px);
          background-size: 36px 36px;
        }
        .login-glow { position: fixed; border-radius: 50%; filter: blur(90px); pointer-events: none; }
        .login-input {
          width: 100%; height: 44px; border-radius: 12px; padding: 0 42px;
          background: rgba(2,6,23,.6); border: 1px solid rgba(148,163,184,.22);
          color: #F1F5F9; font-size: 13.5px; outline: none; transition: .18s;
        }
        .login-input:focus { border-color: #6366F1; box-shadow: 0 0 0 3px rgba(99,102,241,.18); }
        .login-input::placeholder { color: #64748B; }
        .login-btn { transition: all .15s ease; }
        .login-btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 10px 28px rgba(79,70,229,.55) !important; }
        .login-btn:not(:hover) { box-shadow: 0 8px 24px rgba(79,70,229,.45); }
        .login-btn:disabled { opacity: .75; cursor: wait; }
        .login-shake { animation: loginShake .4s ease; }
        @keyframes loginShake { 0%,100% { transform: translateX(0); } 25% { transform: translateX(-5px); } 75% { transform: translateX(5px); } }
      `}</style>
      <div className="login-bg-grid" style={{ position: 'absolute', inset: 0 }}>
        <div className="login-glow" style={{ width: 560, height: 560, background: 'rgba(79,70,229,.32)', top: -180, left: -120 }} />
        <div className="login-glow" style={{ width: 460, height: 460, background: 'rgba(124,58,237,.26)', bottom: -160, right: -100 }} />
        <div className="login-glow" style={{ width: 300, height: 300, background: 'rgba(6,182,212,.14)', top: '30%', right: '22%' }} />
      </div>

      <main style={{ position: 'relative', zIndex: 10, minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 24 }}>
        <div className="fade-up" style={{
          width: 920, borderRadius: 24, display: 'grid', gridTemplateColumns: '1fr 1fr', overflow: 'hidden',
          background: 'rgba(15,23,42,.62)', border: '1px solid rgba(148,163,184,.16)',
          boxShadow: '0 32px 80px rgba(0,0,0,.5), inset 0 1px 0 rgba(255,255,255,.06)',
        }}>

          {/* 左侧 · 品牌与架构叙事 */}
          <section style={{ padding: 40, borderRight: '1px solid rgba(51,65,85,.5)', position: 'relative' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
              <div style={{
                width: 44, height: 44, borderRadius: 12, display: 'grid', placeItems: 'center',
                color: '#fff', fontSize: 17,
                background: 'linear-gradient(135deg,#4F46E5,#7C3AED)', boxShadow: '0 6px 20px rgba(79,70,229,.5)',
              }}><i className="fa-solid fa-bolt" /></div>
              <div>
                <div style={{ color: '#fff', fontWeight: 700, fontSize: 17, lineHeight: 1.25 }}>Zone LLM Gateway</div>
                <div style={{ fontSize: 11, color: '#94A3B8' }}>自研大模型网关 · 管理控制台</div>
              </div>
            </div>

            <h1 style={{ marginTop: 36, fontSize: 22, fontWeight: 700, color: '#fff', lineHeight: 1.45 }}>
              一个别名 · 多条容灾链<br />
              <span className="ai-grad-text" style={{ backgroundImage: 'linear-gradient(90deg,#818CF8,#22D3EE)', WebkitBackgroundClip: 'text', backgroundClip: 'text', color: 'transparent' }}>
                每一次调用都可观测
              </span>
            </h1>
            <p style={{ marginTop: 12, fontSize: 12.5, color: '#94A3B8', lineHeight: 1.75 }}>
              OpenAI 兼容 /v1 · SSE 字节级透传 · 渠道健康容灾<br />
              三层路由解析（Key → 应用 → 全局）· 用量计量与告警
            </p>

            <div style={{ marginTop: 32, display: 'flex', alignItems: 'center', gap: 8, fontSize: 11 }}>
              <div style={miniNode}>
                <div style={{ color: '#CBD5E1', whiteSpace: 'nowrap' }}><i className="fa-solid fa-mobile-screen" /> 客户端</div>
              </div>
              <i className="fa-solid fa-angles-right" style={{ color: '#818CF8' }} />
              <div style={{ borderRadius: 8, padding: '8px 12px', textAlign: 'center', border: '1px solid rgba(129,140,248,.5)', background: 'rgba(79,70,229,.2)' }}>
                <div style={{ color: '#C7D2FE', fontWeight: 600, whiteSpace: 'nowrap' }}><i className="fa-solid fa-shield-halved" /> 网关 :8215</div>
                <div style={{ fontSize: 10, color: '#94A3B8', marginTop: 2 }}>认证→限流→路由→容灾</div>
              </div>
              <i className="fa-solid fa-angles-right" style={{ color: '#818CF8' }} />
              <div style={miniNode}>
                <div style={{ color: '#CBD5E1', whiteSpace: 'nowrap' }}><i className="fa-solid fa-server" /> 上游渠道</div>
                <div style={{ fontSize: 10, color: '#94A3B8', marginTop: 2, whiteSpace: 'nowrap' }}>zhipu · siliconflow · deepseek</div>
              </div>
            </div>

            <div style={{ marginTop: 32, display: 'flex', flexWrap: 'wrap', gap: 8 }}>
              {['SSE 8,880 流零丢帧', 'TTFT P99 ≈ 32ms', '配置热生效 ≤ 5s'].map((s) => (
                <span key={s} style={{ borderRadius: 999, padding: '6px 12px', fontSize: 11.5, color: '#C7D2FE', background: 'rgba(79,70,229,.14)', border: '1px solid rgba(129,140,248,.3)' }}>{s}</span>
              ))}
            </div>
            <div style={{ marginTop: 36, fontSize: 11, color: '#64748B' }}>数据面 /v1 与管理面 /api 同端口 :8215 · 控制台 :5209</div>
          </section>

          {/* 右侧 · 登录表单 */}
          <section style={{ padding: 40, display: 'flex', flexDirection: 'column', justifyContent: 'center' }}>
            <div style={{
              display: 'inline-flex', alignItems: 'center', gap: 8, alignSelf: 'flex-start',
              borderRadius: 999, padding: '5px 12px', fontSize: 11, marginBottom: 28,
              background: 'rgba(16,185,129,.12)', border: '1px solid rgba(16,185,129,.35)', color: '#6EE7B7',
            }}>
              <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#34D399', boxShadow: '0 0 6px rgba(52,211,153,.8)' }} />
              数据面在线 · 登录后同步路由与渠道配置
            </div>

            <h2 style={{ color: '#fff', fontWeight: 700, fontSize: 17 }}>登录控制台</h2>
            <p style={{ color: '#94A3B8', fontSize: 12.5, marginTop: 4 }}>管理面可吊销会话（2h）· 单管理员模式</p>

            <form onSubmit={submit} style={{ marginTop: 28 }}>
              <div style={{ position: 'relative', marginBottom: 16 }}>
                <i className="fa-regular fa-user" style={{ position: 'absolute', left: 14, top: '50%', transform: 'translateY(-50%)', color: '#64748B', fontSize: 13 }} />
                <input className="login-input" value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="off" placeholder="管理员账号" />
              </div>
              <div style={{ position: 'relative', marginBottom: 12 }}>
                <i className="fa-solid fa-lock" style={{ position: 'absolute', left: 14, top: '50%', transform: 'translateY(-50%)', color: '#64748B', fontSize: 13 }} />
                <input className="login-input" type={showPwd ? 'text' : 'password'} value={password} onChange={(e) => setPassword(e.target.value)} placeholder="密码" />
                <a onClick={() => setShowPwd(!showPwd)} style={{ position: 'absolute', right: 14, top: '50%', transform: 'translateY(-50%)', color: '#64748B', fontSize: 13 }}>
                  {showPwd ? <EyeOutlined /> : <EyeInvisibleOutlined />}
                </a>
              </div>

              {err && (
                <div className="fade-up" style={tipStyle('#F87171', 'rgba(248,113,113,.1)', 'rgba(248,113,113,.35)')}>
                  <i className="fa-solid fa-circle-exclamation" /> {err}
                </div>
              )}
              {lockSec !== null && (
                <div className="fade-up" style={{ ...tipStyle('#FBBF24', 'rgba(251,191,36,.1)', 'rgba(251,191,36,.35)'), marginBottom: 16 }}>
                  <i className="fa-solid fa-hourglass-half" /> 失败次数过多，已锁定 <span style={{ fontFamily: 'var(--font-mono, monospace)' }}>{lockSec}</span>s
                </div>
              )}

              <button type="submit" disabled={loading} className="login-btn" style={{
                width: '100%', height: 44, borderRadius: 12, fontWeight: 600, color: '#fff', fontSize: 14,
                background: 'linear-gradient(135deg,#4F46E5,#7C3AED)', border: 'none',
                display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, marginTop: 12,
              }}>
                <i className={loading ? 'fa-solid fa-circle-notch fa-spin' : 'fa-solid fa-right-to-bracket'} />
                {loading ? '正在建立会话…' : '登录控制台'}
              </button>
            </form>

            {sources.length > 0 && (
              <>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12, margin: '22px 0 14px', color: '#475569', fontSize: 11 }}>
                  <span style={{ flex: 1, height: 1, background: 'rgba(148,163,184,.18)' }} />
                  或使用企业身份源登录
                  <span style={{ flex: 1, height: 1, background: 'rgba(148,163,184,.18)' }} />
                </div>
                <div style={{ display: 'flex', gap: 10 }}>
                  {sources.map((s) => (
                    <button key={s.type} type="button" onClick={() => { window.location.href = s.authorizeUrl; }}
                      style={{
                        flex: 1, height: 42, borderRadius: 12, cursor: 'pointer', fontSize: 13, fontWeight: 500,
                        color: '#E2E8F0', background: 'rgba(79,70,229,.14)', border: '1px solid rgba(129,140,248,.32)',
                        display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, transition: '.15s',
                      }}>
                      <i className="fa-solid fa-id-badge" /> {SOURCE_LABEL[s.type] ?? s.type}
                    </button>
                  ))}
                </div>
              </>
            )}

            <div style={{ marginTop: 24, display: 'flex', alignItems: 'center', gap: 8, fontSize: 11, color: '#64748B' }}>
              <i className="fa-solid fa-shield-halved" style={{ color: '#34D399' }} /> 会话令牌 · 2h 可吊销 · 5 次失败锁定 10min
            </div>
          </section>
        </div>
      </main>
    </div>
  );
}

const miniNode: React.CSSProperties = {
  borderRadius: 8, padding: '8px 12px', textAlign: 'center',
  background: 'rgba(148,163,184,.1)', border: '1px solid rgba(148,163,184,.22)',
};

const tipStyle = (color: string, bg: string, border: string): React.CSSProperties => ({
  display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, color, background: bg,
  border: `1px solid ${border}`, borderRadius: 8, padding: '8px 12px', marginBottom: 12,
});
