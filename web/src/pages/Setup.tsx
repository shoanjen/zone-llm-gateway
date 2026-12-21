import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Modal, Input, Select, App } from 'antd';
import { UserOutlined, TeamOutlined, CheckCircleOutlined } from '@ant-design/icons';
import Field from '../components/Field';
import api from '../api/client';
import { useAuth } from '../stores/auth';

/**
 * 初始化向导（1:1 对齐 prototype/pages/members.html 同代 v6 令牌；spec 003 contracts/frontend.md）：
 * 步骤 1 建超管（成功即登录态）→ 步骤 2（可选）配身份源（连通失败可跳过）→ 完成进控制台。
 * 已初始化的部署访问本页自动跳 /login；未初始化访问受控页由全局守卫跳本页。
 */
export default function Setup() {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const login = useAuth((s) => s.login);
  const setMe = useAuth((s) => s.setMe);
  const [step, setStep] = useState<1 | 2 | 3>(1);
  const [admin, setAdmin] = useState({ username: 'admin', password: '', name: '' });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(false);
  const [sourceType, setSourceType] = useState<string | null>(null);
  const [credential, setCredential] = useState({ appKey: '', appSecret: '', corpId: '', agentId: '' });
  const [skipTest, setSkipTest] = useState(false);
  const [origin] = useState(() => window.location.origin);

  useEffect(() => {
    // 已初始化（含并发首建）→ 跳登录
    api<{ initialized: boolean }>('GET', '/setup/status')
      .then((res) => {
        if (res.initialized) navigate('/login', { replace: true });
      })
      .catch(() => { /* 状态不可达时留在向导 */ });
  }, [navigate]);

  const createAdmin = async () => {
    const e: Record<string, string> = {};
    if (!admin.username.trim()) e.username = '请输入登录账号';
    if (!admin.password) e.password = '请输入初始密码';
    if (Object.keys(e).length) { setErrors(e); return; }
    setLoading(true);
    try {
      const res = await api<{ token: string; username: string }>('POST', '/setup/admin', {
        username: admin.username, password: admin.password, name: admin.name || null,
      });
      login(res.token, res.username);
      try {
        setMe(await api('GET', '/auth/me'));
      } catch { /* 画像失败不阻断 */ }
      message.success('超级管理员已创建');
      setStep(2);
    } catch (err) {
      setErrors({ _: err instanceof Error ? err.message : '创建失败' });
    } finally {
      setLoading(false);
    }
  };

  const saveSource = async () => {
    setLoading(true);
    try {
      const payload: Record<string, string> = { appKey: credential.appKey, appSecret: credential.appSecret };
      if (credential.corpId) payload.corpId = credential.corpId;
      if (credential.agentId) payload.agentId = credential.agentId;
      await api('POST', '/setup/identity-source', {
        type: sourceType, credential: payload, redirectUri: `${origin}/login/callback`, skipTest,
      });
      message.success('身份源已启用');
      setStep(3);
    } catch (err) {
      message.error(err instanceof Error ? err.message : '保存失败（可勾选「跳过连通性测试」重试）');
    } finally {
      setLoading(false);
    }
  };

  const finish = () => {
    navigate('/dashboard', { replace: true });
  };

  const needsCorp = sourceType === 'WECOM' || sourceType === 'DINGTALK';

  return (
    <div style={{ minHeight: '100vh', background: 'var(--bg-deep, #F8FAFC)', display: 'grid', placeItems: 'center', padding: 24 }}>
      <div className="gw-card" style={{ width: 560, maxWidth: '96vw', padding: '28px 30px', borderRadius: 16 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 4 }}>
          <i className="fa-solid fa-wand-magic-sparkles" style={{ color: 'var(--primary)' }} />
          <span style={{ fontWeight: 600, fontSize: 17 }}>初始化向导</span>
        </div>
        <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 18 }}>
          全新安装引导：创建第一个超级管理员 →（可选）配置身份源 → 进入控制台。全程无需编辑配置文件。
        </div>

        {/* 步骤指示 */}
        <div style={{ display: 'flex', gap: 8, marginBottom: 20 }}>
          {[1, 2, 3].map((s) => (
            <div key={s} style={{
              flex: 1, height: 4, borderRadius: 4,
              background: s <= step ? 'var(--primary)' : 'var(--border, #E2E8F0)',
            }} />
          ))}
        </div>

        {step === 1 && (
          <div>
            <div style={{ fontWeight: 500, marginBottom: 14 }}><UserOutlined style={{ marginRight: 8, color: 'var(--primary)' }} />创建第一个超级管理员</div>
            <Field label="登录账号" en="username" required error={errors.username}>
              <Input value={admin.username} onChange={(e) => setAdmin({ ...admin, username: e.target.value })} placeholder="wizadmin" className="mono" />
            </Field>
            <Field label="姓名" en="name">
              <Input value={admin.name} onChange={(e) => setAdmin({ ...admin, name: e.target.value })} placeholder="向导管理员" />
            </Field>
            <Field label="初始密码" en="password" required error={errors.password} hint="8–72 字节；落库为 BCrypt">
              <Input.Password value={admin.password} onChange={(e) => setAdmin({ ...admin, password: e.target.value })} placeholder="8–72 字节" />
            </Field>
            {errors._ && <div style={{ color: 'var(--danger)', fontSize: 12, marginBottom: 8 }}>{errors._}</div>}
            <button className="btn-primary" style={{ width: '100%', justifyContent: 'center' }} disabled={loading} onClick={createAdmin}>
              创建并继续
            </button>
          </div>
        )}

        {step === 2 && (
          <div>
            <div style={{ fontWeight: 500, marginBottom: 14 }}><TeamOutlined style={{ marginRight: 8, color: 'var(--primary)' }} />配置外部身份源（可选）</div>
            <Field label="身份源" en="source" hint="飞书 / 企业微信 / 钉钉；也可跳过仅用本地账号">
              <Select style={{ width: '100%' }} placeholder="选择身份源" value={sourceType}
                onChange={(v) => setSourceType(v as string)}
                options={[{ value: 'FEISHU', label: '飞书' }, { value: 'WECOM', label: '企业微信' }, { value: 'DINGTALK', label: '钉钉' }]} />
            </Field>
            {sourceType && (
              <>
                <Field label="App Key / Corp ID" en="appKey">
                  <Input className="mono" value={credential.appKey} onChange={(e) => setCredential({ ...credential, appKey: e.target.value })} placeholder="cli_xxx" />
                </Field>
                <Field label="App Secret" en="appSecret">
                  <Input.Password value={credential.appSecret} onChange={(e) => setCredential({ ...credential, appSecret: e.target.value })} placeholder="凭据将 AES-GCM 加密落库" />
                </Field>
                {needsCorp && (
                  <Field label="Agent ID" en="agentId">
                    <Input className="mono" value={credential.agentId} onChange={(e) => setCredential({ ...credential, agentId: e.target.value })} placeholder="1000002" />
                  </Field>
                )}
                <Field label="OAuth 回跳地址" en="redirect_uri">
                  <Input className="mono" value={`${origin}/login/callback`} disabled />
                </Field>
                <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--text-secondary)', margin: '4px 0 14px' }}>
                  <input type="checkbox" checked={skipTest} onChange={(e) => setSkipTest(e.target.checked)} />
                  跳过连通性测试（无外网环境可先跳过，后续在「身份源」页测试）
                </label>
              </>
            )}
            <div style={{ display: 'flex', gap: 10 }}>
              {sourceType && (
                <button className="btn-primary" style={{ flex: 1, justifyContent: 'center' }} disabled={loading} onClick={saveSource}>
                  保存并启用
                </button>
              )}
              <button className="btn" style={{ flex: 1, justifyContent: 'center' }} onClick={() => setStep(3)}>
                跳过，使用本地账号
              </button>
            </div>
          </div>
        )}

        {step === 3 && (
          <div style={{ textAlign: 'center', padding: '12px 0' }}>
            <CheckCircleOutlined style={{ fontSize: 40, color: 'var(--success, #059669)' }} />
            <div style={{ fontWeight: 600, fontSize: 16, margin: '10px 0 4px' }}>初始化完成</div>
            <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 18 }}>
              第一个超级管理员已就绪{sourceType ? '，外部身份源已启用' : '（本地账号模式）'}。进入控制台开始建团队与项目。
            </div>
            <button className="btn-primary" style={{ width: '100%', justifyContent: 'center' }} onClick={finish}>
              进入控制台
            </button>
          </div>
        )}
      </div>

      <Modal open={false} onCancel={() => { }} />
    </div>
  );
}
