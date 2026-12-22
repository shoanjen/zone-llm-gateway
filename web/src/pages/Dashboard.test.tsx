import { act, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn() }));
vi.mock('echarts-for-react', () => ({ default: () => <div data-testid="trend-chart" /> }));
import api from '../api/client';
import { applyConsoleConfig, resetRuntimeConfigForTest } from '../api/runtimeConfig';
import Dashboard, { tokenTrendBadge } from './Dashboard';

function mockApi(yesterdayTokens: number) {
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_m: string, path: string) => {
    if (path === '/stats/overview') return Promise.resolve({ requests: 12, success: 10, tokens: 150, cost: 0.5 });
    if (path === '/monitor/snapshot') {
      return Promise.resolve({ qpsRecent1m: 3, requests5m: 9, errorRate5m: 0.1, activeStreams: 2, activeConcurrency: 7, meterDropped: 0, channels: [] });
    }
    if (path === '/stats/trend') {
      return Promise.resolve([
        { date: '2026-12-12', requests: 5, tokens: yesterdayTokens, cost: 0, errors: 0 },
        { date: '2026-12-13', requests: 12, tokens: 150, cost: 0, errors: 2 },
      ]);
    }
    return Promise.resolve({});
  });
}

beforeEach(() => {
  mockApi(100);
  resetRuntimeConfigForTest();   // 未下发平台地址：失败请求检索卡片不显示
});

describe('tokenTrendBadge', () => {
  it('computes day-over-day change from the last two rows', () => {
    expect(tokenTrendBadge([{ tokens: 100 }, { tokens: 150 }] as never)).toBe('+50.0%');
    expect(tokenTrendBadge([{ tokens: 200 }, { tokens: 150 }] as never)).toBe('-25.0%');
  });

  it('returns null without a usable baseline', () => {
    expect(tokenTrendBadge([] as never)).toBeNull();
    expect(tokenTrendBadge([{ tokens: 150 }] as never)).toBeNull();
    expect(tokenTrendBadge([{ tokens: 0 }, { tokens: 150 }] as never)).toBeNull();
  });

  it('uses only the last two rows and keeps one decimal', () => {
    expect(tokenTrendBadge([{ tokens: 1 }, { tokens: 300 }, { tokens: 400 }] as never)).toBe('+33.3%');
    expect(tokenTrendBadge([{ tokens: 100 }, { tokens: 100 }] as never)).toBe('0.0%');
    // 四舍五入后为 0 的微小变化不出现 -0.0%
    expect(tokenTrendBadge([{ tokens: 10000 }, { tokens: 9999 }] as never)).toBe('0.0%');
  });
});

describe('Dashboard KPI line', () => {
  it('shows real concurrency and the computed trend', async () => {
    mockApi(100);
    const { container } = render(<Dashboard />);
    expect(await screen.findByText('+50.0%')).toBeInTheDocument();
    expect(screen.getByText((_t, el) => el?.tagName === 'SPAN' && /并发\s*7\s*·\s*SSE\s*2/.test(el.textContent ?? ''))).toBeInTheDocument();
    expect(container.textContent).not.toContain('+12.4%');
  });

  it('hides the trend badge when yesterday has no tokens', async () => {
    mockApi(0);
    render(<Dashboard />);
    // 等趋势数据到达并落到组件上（角标若仍为写死值，此刻必然可见）
    await waitFor(() => expect((api as Mock).mock.calls.filter((c) => c[1] === '/stats/trend').length).toBeGreaterThanOrEqual(1));
    await act(async () => { await Promise.resolve(); });
    expect(screen.queryByText(/[+-]\d+\.\d%/)).toBeNull();
  });
});


describe('失败请求检索卡片（运行时配置）', () => {
  it('未配置平台地址时不显示卡片', async () => {
    render(<Dashboard />);
    await screen.findByText('+50.0%');
    expect(screen.queryByText('在 Grafana 中查看失败请求')).toBeNull();
  });

  it('applyConsoleConfig 下发后显示卡片并携带地址', async () => {
    applyConsoleConfig({ signSecret: 's', logPlatformUrl: 'http://g:4702' });
    const { container } = render(<Dashboard />);
    await screen.findByText('+50.0%');
    const link = container.querySelector<HTMLAnchorElement>('a[href*="g:4702/d/zlog-search"]');
    expect(link).not.toBeNull();
    expect(link!.getAttribute('href')).toContain('http://g:4702/d/zlog-search');
  });
});

describe('Dashboard · 批3a 预算条', () => {
  it('renders strip only when watch/over counts non-zero', async () => {
    (api as Mock).mockImplementation((_m: string, path: string) => {
      if (path === '/stats/overview') return Promise.resolve({ requests: 0, success: 0, tokens: 0, cost: 0 });
      if (path === '/monitor/snapshot') return Promise.resolve({ qpsRecent1m: 0, requests5m: 0, errorRate5m: 0, activeStreams: 0, activeConcurrency: 0, meterDropped: 0, channels: [] });
      if (path === '/stats/trend') return Promise.resolve([]);
      if (path === '/budgets/status') return Promise.resolve({ watchCount: 2, overCount: 1, items: [] });
      return Promise.resolve({});
    });
    render(<Dashboard />);
    expect(await screen.findByText(/触阈/)).toBeInTheDocument();
    expect(screen.getByText(/超支/)).toBeInTheDocument();
  });
});
