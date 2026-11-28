import { useEffect, useRef, useState } from 'react';
import { Select, Slider, App } from 'antd';
import api from '../api/client';
import { applySign } from '../api/sign';

interface Meta { channel?: string; retried?: number; ttftMs?: number; tokens?: number; estimated?: boolean; traceId?: string; success?: boolean; }
interface ChatMsg { role: 'user' | 'assistant'; content: string; meta?: Meta; }

/** Playground 调试台（1:1 对齐 prototype/pages/playground.html：流式打字机 + 停止 + 元数据入场 + 参数面板） */
export default function Playground() {
  // 静态 message 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message } = App.useApp();
  const [alias, setAlias] = useState('glm-4-flash');
  const [temperature, setTemperature] = useState(0.7);
  const [maxTokens, setMaxTokens] = useState(512);
  const [topP, setTopP] = useState(0.9);
  const [msgs, setMsgs] = useState<ChatMsg[]>([]);
  const [input, setInput] = useState('');
  const [streaming, setStreaming] = useState(false);
  const [sentCount, setSentCount] = useState(0);
  const abortRef = useRef<AbortController | null>(null);
  const chatRef = useRef<HTMLDivElement>(null);

  useEffect(() => { chatRef.current?.scrollTo({ top: chatRef.current.scrollHeight }); }, [msgs]);

  const send = async () => {
    const text = input.trim();
    if (!text || streaming) return;
    setInput('');
    setMsgs((m) => [...m, { role: 'user', content: text }, { role: 'assistant', content: '' }]);
    setStreaming(true);
    const ctrl = new AbortController();
    abortRef.current = ctrl;
    let ttftMarked = false;
    try {
      // 裸 fetch 也走 Zone 接口签名（stamp 注入 body 顶层，签名经 Zone-Access-Token 头）
      const signed = applySign('POST', '/api/admin/v1/playground/chat', {
        model: alias, messages: [{ role: 'user', content: text }], temperature, max_tokens: maxTokens, top_p: topP, stream: true,
      });
      const resp = await fetch(signed.url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Zone-Auth-Token': localStorage.getItem('gw_token') ?? '',
          'Zone-Access-Token': signed.sign,
        },
        signal: ctrl.signal,
        body: JSON.stringify(signed.data),
      });
      if (!resp.ok || !resp.body) throw new Error(`HTTP ${resp.status}`);
      const reader = resp.body.getReader();
      const decoder = new TextDecoder();
      let buf = '';
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        buf += decoder.decode(value, { stream: true });
        // SSE 帧：event:name? + data: 行
        const events = buf.split('\n\n');
        buf = events.pop() ?? '';
        for (const evt of events) {
          const lines = evt.split('\n');
          const name = lines.find((l) => l.startsWith('event:'))?.slice(6).trim();
          const data = lines.find((l) => l.startsWith('data:'))?.slice(5).trim();
          if (!data) continue;
          if (name === 'error') {
            const e = JSON.parse(data).error;
            message.error(`${e.code}: ${e.message}`);
          } else if (name === 'meta') {
            const meta = JSON.parse(data) as Meta;
            setMsgs((m) => m.map((x, i) => i === m.length - 1 ? { ...x, meta } : x));
          } else if (data === '[DONE]') {
            // 终止帧（meta 事件随后由 end 事件/服务端 complete 收尾）
          } else {
            try {
              const chunk = JSON.parse(data);
              const delta = chunk.choices?.[0]?.delta?.content;
              if (delta !== undefined) {
                if (!ttftMarked) ttftMarked = true;
                setMsgs((m) => m.map((x, i) => i === m.length - 1 ? { ...x, content: x.content + delta } : x));
              }
            } catch { /* 透传帧解析失败不影响渲染 */ }
          }
        }
      }
    } catch (e) {
      if ((e as Error).name !== 'AbortError') message.error(e instanceof Error ? e.message : '调用失败');
    } finally {
      setStreaming(false);
      abortRef.current = null;
      setSentCount((c) => c + 1);
    }
  };

  const stop = () => abortRef.current?.abort();

  return (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 280px', minHeight: 'calc(100vh - 112px)', margin: -28, paddingTop: 0 }}>
      {/* 对话区 */}
      <div style={{ display: 'flex', flexDirection: 'column', borderRight: '1px solid var(--border)', minWidth: 0 }}>
        <div ref={chatRef} style={{ flex: 1, overflowY: 'auto', padding: 28, display: 'flex', flexDirection: 'column', gap: 20 }}>
          {msgs.length === 0 && (
            <div style={{ textAlign: 'center', color: 'var(--text-muted)', marginTop: 80, fontSize: 12 }} className="mono">
              <i className="fa-solid fa-terminal" style={{ fontSize: 28, display: 'block', marginBottom: 12, color: 'var(--primary)' }} />
              Playground 复用数据面同一条调用管道（治理/路由/容灾/计量语义一致）<br />调用归属 <span style={{ color: 'var(--primary)' }}>playground</span> 虚拟应用
            </div>
          )}
          {msgs.map((m, i) => (
            <div key={i} className="fade-up" style={{ display: 'flex', justifyContent: m.role === 'user' ? 'flex-end' : 'flex-start' }}>
              <div style={{ maxWidth: m.role === 'user' ? '70%' : '78%' }}>
                <div style={{
                  borderRadius: 12, padding: m.role === 'user' ? '10px 16px' : '12px 16px',
                  fontSize: 13, lineHeight: '24px',
                  ...(m.role === 'user'
                    ? { background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderTopRightRadius: 4 }
                    : { ...bubbleAi, borderTopLeftRadius: 4 }),
                }}>
                  {m.content}
                  {streaming && i === msgs.length - 1 && m.role === 'assistant' && <span className="caret" />}
                </div>
                {m.role === 'assistant' && m.meta && (
                  <div className="mono" style={{ marginTop: 6, display: 'flex', gap: 12, fontSize: 10, color: 'var(--text-muted)', alignItems: 'center' }}>
                    <span><i className="fa-solid fa-server" style={{ color: m.meta.success ? 'var(--primary)' : 'var(--danger)', marginRight: 4 }} />命中 <span style={{ color: 'var(--text-primary)' }}>{m.meta.channel ?? '—'}</span></span>
                    {m.meta.ttftMs != null && <span>TTFT <span style={{ color: 'var(--text-primary)' }}>{m.meta.ttftMs}ms</span></span>}
                    {m.meta.tokens != null && <span>tokens <span style={{ color: 'var(--text-primary)' }}>{m.meta.tokens}</span>{m.meta.estimated && <span style={{ color: 'var(--warning)' }}> 估</span>}</span>}
                    {!!m.meta.retried && <span style={{ color: 'var(--danger)' }}>容灾 {m.meta.retried} 次</span>}
                    <i className="fa-regular fa-copy" style={{ cursor: 'pointer' }} onClick={() => { navigator.clipboard?.writeText(m.content); message.success('已复制'); }} />
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
        <div style={{ padding: 20, borderTop: '1px solid var(--border)' }}>
          <div style={{ background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 12, padding: 12, transition: 'box-shadow .15s ease' }}>
            <textarea value={input} onChange={(e) => setInput(e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(); } }}
              rows={2} placeholder="输入消息，Enter 发送 · Shift+Enter 换行"
              style={{ width: '100%', background: 'transparent', fontSize: 13, resize: 'none', outline: 'none', color: 'var(--text-primary)', border: 'none' }} />
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 6 }}>
              <div className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>
                <i className="fa-solid fa-circle-info" style={{ marginRight: 4 }} />流式输出 · 参数见右侧 · 已发 {sentCount} 次
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                {streaming && <button className="btn-primary" onClick={stop} style={stopBtn}><i className="fa-solid fa-stop" style={{ marginRight: 4 }} />停止</button>}
                <button className="btn-primary" onClick={send} disabled={streaming} style={{ ...primaryBtn, opacity: streaming ? .5 : 1 }}>
                  <i className="fa-solid fa-paper-plane" style={{ marginRight: 6 }} />发送
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* 参数面板 */}
      <div style={{ padding: 20, overflowY: 'auto', fontSize: 12 }}>
        <div>
          <label style={{ color: 'var(--text-secondary)', display: 'block', marginBottom: 6 }}>模型别名</label>
          <Select value={alias} onChange={setAlias} style={{ width: '100%' }}
            options={['glm-4-flash', 'deepseek-chat', 'glm-4.1v-thinking-flash', 'qwen2.5-7b'].map((a) => ({ value: a, label: a }))} />
          <div className="mono" style={{ marginTop: 8, fontSize: 10, color: 'var(--text-muted)', lineHeight: '16px' }}>
            容灾链见「路由管理」页 · 保存后 5s 热生效
          </div>
        </div>
        {[
          { label: 'temperature', value: temperature, set: setTemperature, min: 0, max: 1, step: 0.1, fmt: (v: number) => v.toFixed(1) },
          { label: 'max_tokens', value: maxTokens, set: setMaxTokens, min: 16, max: 2048, step: 16, fmt: (v: number) => String(v) },
          { label: 'top_p', value: topP, set: setTopP, min: 0, max: 1, step: 0.05, fmt: (v: number) => v.toFixed(2) },
        ].map((s) => (
          <div key={s.label} style={{ marginTop: 20 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--text-secondary)', marginBottom: 6 }}>
              <span>{s.label}</span><span className="mono" style={{ color: 'var(--primary)' }}>{s.fmt(s.value)}</span>
            </div>
            <Slider min={s.min} max={s.max} step={s.step} value={s.value} onChange={(v) => s.set(v)} tooltip={{ open: false }} styles={{ track: { background: 'var(--primary)' }, rail: { background: 'var(--border)' } }} />
          </div>
        ))}
        <div style={{ marginTop: 20, paddingTop: 16, borderTop: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', color: 'var(--text-secondary)' }}>
          <span>流式输出</span><span className="mono" style={{ fontSize: 10, color: 'var(--success)' }}>SSE ON</span>
        </div>
      </div>
    </div>
  );
}

const bubbleAi: React.CSSProperties = { background: 'rgba(79,70,229,.06)', border: '1px solid rgba(79,70,229,.18)' };
const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '6px 12px' };
const stopBtn: React.CSSProperties = { ...primaryBtn, color: 'var(--danger)', background: 'rgba(225,29,72,.1)', border: '1px solid rgba(225,29,72,.4)' };
