import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Drawer, Input, Select, DatePicker, App } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import Pager from '../components/Pager';
import EmptyState from '../components/EmptyState';
import api from '../api/client';

interface Attempt { channel: string; code: string; costMs: number; }
interface LogRow {
  id: number; traceId: string; appId: number; alias: string; channelId?: number; upstreamModel?: string;
  httpStatus: number; gwCode?: string; promptTokens: number; completionTokens: number; totalTokens: number;
  estimated: number; ttftMs?: number; latencyMs: number; retried: number; attemptsJson?: string; summary?: string; createdAt: string;
}

const statusBadge = (l: LogRow) => {
  const s = l.httpStatus;
  const color = s < 300 ? 'var(--success)' : s === 499 || s === 429 || s === 403 ? 'var(--warning)' : 'var(--danger)';
  const label = s === 499 ? '499 断连' : String(s);
  return <span className="badge" style={{ borderColor: `${color}66`, color }}>{label}{l.gwCode ? ` ${l.gwCode}` : ''}</span>;
};

/** 调用日志（1:1 对齐 prototype/pages/logs.html：过滤条 + 明细 + attempts 时间线抽屉 + cURL 复制） */
export default function Logs() {
  // 静态 message 不继承 ConfigProvider 暗色主题，须用 App 实例
  const { message } = App.useApp();
  const [rows, setRows] = useState<LogRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(20);
  const [filters, setFilters] = useState<{ alias?: string; status?: string; traceId?: string }>({});
  const [detail, setDetail] = useState<{ log: LogRow; curl: string } | null>(null);
  const [range, setRange] = useState<[Dayjs | null, Dayjs | null] | null>(null);
  const { pathname } = useLocation();
  // 路由切换时自动关闭抽屉（避免遮罩挡住侧边栏导航）
  useEffect(() => { setDetail(null); }, [pathname]);

  const load = async () => {
    const out = await api<{ records: LogRow[]; total: number }>('POST', '/logs/page', {
      page, size,
      alias: filters.alias || undefined,
      status: filters.status || undefined,
      traceId: filters.traceId || undefined,
      start: range && range[0] ? range[0].format('YYYY-MM-DDTHH:mm:ss') : undefined,
      end: range && range[1] ? range[1].format('YYYY-MM-DDTHH:mm:ss') : undefined,
    });
    setRows(out.records);
    setTotal(out.total);
  };
  // 时间范围纳入依赖：变更即时生效（各过滤控件 onChange 已负责回第一页）
  useEffect(() => { load(); }, [page, size, filters, range]);

  const open = async (traceId: string) => {
    const d = await api<{ log: LogRow; curl: string }>('GET', `/logs/${traceId}`);
    setDetail(d);
  };
  const copyCurl = () => {
    navigator.clipboard?.writeText(detail?.curl ?? '');
    message.success('cURL 已复制（密钥为掩码，重放请替换）');
  };

  const attempts: Attempt[] = detail?.log.attemptsJson ? JSON.parse(detail.log.attemptsJson) : [];

  return (
    <div>
      {/* 过滤条 */}
      <div className="fade-up" style={{ display: 'flex', gap: 10, flexWrap: 'wrap', marginBottom: 20 }}>
        <Select allowClear placeholder="全部别名" style={{ width: 170 }} onChange={(v) => { setFilters({ ...filters, alias: v }); setPage(1); }}
          options={['glm-4-flash', 'deepseek-chat', 'glm-4.1v-thinking-flash', 'qwen2.5-7b'].map((a) => ({ value: a, label: a }))} />
        <Select allowClear placeholder="全部状态" style={{ width: 130 }} onChange={(v) => { setFilters({ ...filters, status: v }); setPage(1); }}
          options={[{ value: 'success', label: '成功' }, { value: 'failed', label: '失败' }]} />
        <Input allowClear placeholder="trace_id 精确匹配" className="mono" style={{ width: 260 }}
          onChange={(e) => setFilters({ ...filters, traceId: e.target.value })} onPressEnter={() => { setPage(1); load(); }} />
        <DatePicker.RangePicker showTime={{ format: 'HH:mm' }} format="MM-DD HH:mm"
          value={range} onChange={(v) => { setRange(v); setPage(1); }}
          placeholder={['开始时间', '结束时间']} style={{ width: 300 }} />
        <button className="btn-primary" onClick={load} style={primaryBtn}><i className="fa-solid fa-rotate" style={{ marginRight: 6 }} />刷新</button>
        <span className="mono" style={{ marginLeft: 'auto', fontSize: 11, color: 'var(--text-muted)', alignSelf: 'center' }}>共 {total.toLocaleString()} 条（90 天保留）</span>
      </div>

      <div className="gw-card fade-up" style={{ overflow: 'hidden' }}>
        <table className="gw-table" style={{ width: '100%', fontSize: 12 }}>
          <thead><tr>{['时间', 'trace_id', '别名 → 上游', '渠道', 'tokens', 'TTFT', '延迟', '状态', '重试'].map((h, idx) => (
            <th key={h} style={{ textAlign: idx >= 4 && idx <= 7 ? 'right' : idx === 8 ? 'right' : 'left', padding: '10px 20px', fontWeight: 400 }}>{h}</th>
          ))}</tr></thead>
          <tbody className="mono">
            {rows.length === 0 && (
              <tr><td colSpan={9} style={{ padding: 0 }}><EmptyState icon="fa-clock-rotate-left" title="暂无匹配的调用日志" hint="调整过滤条件或时间范围后重试" /></td></tr>
            )}
            {rows.map((l) => (
              <tr key={l.traceId} onClick={() => open(l.traceId)} style={{ cursor: 'pointer' }}>
                <td style={{ padding: '10px 20px', color: 'var(--text-secondary)' }}>{String(l.createdAt).slice(11, 19)}</td>
                <td style={{ color: 'var(--primary)' }}>{l.traceId.slice(0, 12)}…</td>
                <td>{l.alias} {l.upstreamModel && l.upstreamModel !== l.alias && <span style={{ color: 'var(--text-muted)' }}>→ {l.upstreamModel}</span>}</td>
                <td style={{ color: l.channelId ? 'var(--text-primary)' : 'var(--danger)' }}>{l.channelId ?? '—'}</td>
                <td style={{ textAlign: 'right', color: 'var(--text-secondary)' }}>{l.promptTokens}/{l.completionTokens}/{l.totalTokens}{!!l.estimated && <span style={{ color: 'var(--warning)' }}>*</span>}</td>
                <td style={{ textAlign: 'right', color: 'var(--text-muted)' }}>{l.ttftMs ?? '—'}</td>
                <td style={{ textAlign: 'right', color: 'var(--text-muted)' }}>{l.latencyMs}</td>
                <td>{statusBadge(l)}</td>
                <td style={{ textAlign: 'right', paddingRight: 20, color: 'var(--text-secondary)' }}>{l.retried}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <Pager page={page} size={size} total={total} sizes={['10', '20', '50', '100']}
          onChange={(p, s) => { setPage(p); setSize(s); }} />
      </div>

      <Drawer open={!!detail} onClose={() => setDetail(null)} width={560} title={<div><div style={{ fontSize: 14, fontWeight: 500 }}>请求详情</div><code className="mono" style={{ fontSize: 11, color: 'var(--primary)' }}>{detail?.log.traceId}</code></div>}
        extra={<button className="btn-primary" onClick={copyCurl} style={primaryBtn}><i className="fa-regular fa-terminal" style={{ marginRight: 6 }} />复制 cURL</button>}>
        {detail && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 20, fontSize: 13 }}>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3,1fr)', gap: 12 }}>
              <Stat label="状态" value={String(detail.log.httpStatus)} color={detail.log.httpStatus < 400 ? 'var(--success)' : 'var(--danger)'} />
              <Stat label="TTFT / 总延迟" value={`${detail.log.ttftMs ?? '—'} / ${detail.log.latencyMs}ms`} />
              <Stat label="tokens" value={`${detail.log.promptTokens} / ${detail.log.completionTokens} / ${detail.log.totalTokens}${detail.log.estimated ? ' *估' : ''}`} />
            </div>
            <div>
              <h4 style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 12 }}><i className="fa-solid fa-timeline" style={{ color: 'var(--primary)', marginRight: 6 }} />容灾尝试链（attempts）</h4>
              <div>
                {attempts.map((a, i) => (
                  <div key={i} style={{ display: 'flex', alignItems: 'flex-start', gap: 10, position: 'relative', paddingBottom: i < attempts.length - 1 ? 12 : 0 }}>
                    <div style={{ position: 'relative' }}>
                      <span className="tl-dot" style={{ borderColor: a.code === 'ok' ? 'var(--success)' : 'var(--danger)', background: 'transparent', display: 'block' }} />
                      {i < attempts.length - 1 && <span className="tl-line" />}
                    </div>
                    <div style={{ fontSize: 12 }}>
                      <span className="mono">{a.channel}</span>
                      <span className="badge" style={{ marginLeft: 8, borderColor: a.code === 'ok' ? 'rgba(5,150,105,.4)' : 'rgba(225,29,72,.4)', color: a.code === 'ok' ? 'var(--success)' : 'var(--danger)' }}>{a.code}</span>
                      <span className="mono" style={{ marginLeft: 8, fontSize: 10, color: 'var(--text-muted)' }}>{a.costMs}ms</span>
                    </div>
                  </div>
                ))}
              </div>
            </div>
            {detail.log.summary && (
              <div>
                <h4 style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 8 }}><i className="fa-regular fa-comment-dots" style={{ color: 'var(--text-muted)', marginRight: 6 }} />请求摘要（脱敏 · 截断 2KB）</h4>
                <pre className="mono" style={{ background: 'var(--bg-card)', border: '1px solid var(--border)', borderRadius: 8, padding: 12, fontSize: 11, whiteSpace: 'pre-wrap', color: 'var(--text-secondary)', lineHeight: '20px' }}>{detail.log.summary}</pre>
              </div>
            )}
            <div>
              <h4 style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 8 }}><i className="fa-solid fa-terminal" style={{ color: 'var(--info)', marginRight: 6 }} />语义重放（密钥掩码，替换后可执行）</h4>
              <pre className="mono" style={{ background: 'var(--bg-card)', border: '1px solid var(--border)', borderRadius: 8, padding: 12, fontSize: 11, whiteSpace: 'pre-wrap', color: 'var(--text-secondary)', lineHeight: '20px' }}>{detail.curl}</pre>
            </div>
          </div>
        )}
      </Drawer>
    </div>
  );
}

const Stat = ({ label, value, color }: { label: string; value: string; color?: string }) => (
  <div style={{ background: 'var(--bg-card)', border: '1px solid var(--border)', borderRadius: 8, padding: 12 }}>
    <div style={{ fontSize: 10, color: 'var(--text-muted)', marginBottom: 4 }}>{label}</div>
    <span className="mono" style={{ fontSize: 13, color: color ?? 'var(--text-primary)' }}>{value}</span>
  </div>
);

const primaryBtn: React.CSSProperties = { fontSize: 12, padding: '6px 12px' };
