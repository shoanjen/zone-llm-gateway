import { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { App } from 'antd';
import api from '../api/client';
import { useAuth } from '../stores/auth';

/**
 * OAuth 回集中转（US7，research D2）：读 ?source&code → 走既有签名通道 POST /auth/oauth/login
 * → 落 token 跳控制台；失败展示原因并提供返回登录。缺参直接回登录页（不空转）。
 */
const SOURCE_LABEL: Record<string, string> = { FEISHU: '飞书', WECOM: '企业微信', DINGTALK: '钉钉' };

export default function LoginCallback() {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const login = useAuth((s) => s.login);
  const setMe = useAuth((s) => s.setMe);
  const [err, setErr] = useState<string | null>(null);
  const ran = useRef(false);

  useEffect(() => {
    if (ran.current) return;
    ran.current = true;
    const source = params.get('source');
    const code = params.get('code');
    if (!source || !code) {
      navigate('/login', { replace: true });
      return;
    }
    (async () => {
      try {
        const data = await api<{ token: string; username: string }>('POST', '/auth/oauth/login', { source, code });
        login(data.token, data.username);
        try {
          setMe(await api('GET', '/auth/me'));
        } catch { /* 画像失败不阻断 */ }
        message.success(`已通过 ${SOURCE_LABEL[source] ?? source} 登录`);
        navigate('/dashboard', { replace: true });
      } catch (e: unknown) {
        setErr(e instanceof Error ? e.message : '外部登录失败');
      }
    })();
  }, [params, navigate, login, setMe, message]);

  return (
    <div style={{
      minHeight: '100vh', display: 'grid', placeItems: 'center',
      background: '#070B14', color: '#E2E8F0', padding: 24,
    }}>
      <div className="gw-card" style={{
        width: 420, maxWidth: '92vw', padding: '32px 30px', borderRadius: 16, textAlign: 'center',
        background: 'rgba(15,23,42,.62)', border: '1px solid rgba(148,163,184,.16)',
      }}>
        {err ? (
          <>
            <div style={{ fontSize: 34, color: '#F87171', marginBottom: 10 }}>
              <i className="fa-solid fa-circle-exclamation" />
            </div>
            <div style={{ fontWeight: 600, fontSize: 15, marginBottom: 6 }}>外部登录未完成</div>
            <div style={{ fontSize: 12.5, color: '#94A3B8', marginBottom: 20, wordBreak: 'break-all' }}>{err}</div>
            <button className="btn-primary" style={{ width: '100%', justifyContent: 'center' }} onClick={() => navigate('/login', { replace: true })}>
              返回登录
            </button>
          </>
        ) : (
          <>
            <i className="fa-solid fa-circle-notch fa-spin" style={{ fontSize: 30, color: '#818CF8', marginBottom: 14 }} />
            <div style={{ fontSize: 14, color: '#CBD5E1' }}>正在完成外部身份登录…</div>
          </>
        )}
      </div>
    </div>
  );
}
