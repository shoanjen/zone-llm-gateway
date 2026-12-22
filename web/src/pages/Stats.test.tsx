import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn(), downloadFile: vi.fn() }));
vi.mock('echarts-for-react', () => ({ default: () => <div data-testid="chart" /> }));
import api from '../api/client';
import Stats from './Stats';

const teamRows = [
  { key: '数据组', requests: 5, success: 4, promptTokens: 60, completionTokens: 60, tokens: 120, cost: 1, latencyAvgMs: 100 },
  { key: '平台组', requests: 2, success: 2, promptTokens: 30, completionTokens: 30, tokens: 60, cost: 0.5, latencyAvgMs: 90 },
];
const memberRows = [
  { memberId: 7, name: '爱丽丝', requestCount: 4, successCount: 4, totalTokens: 120, cost: 1, ratio: 0.6667 },
];
const keyPage = {
  total: 2,
  records: [
    { keyId: 9, keyName: 'ci-bot', maskedPrefix: 'sk-llm-3fA91…2345', memberId: 7, memberName: '爱丽丝', appId: 5, appName: 'app-5', requestCount: 12904, successCount: 11768, totalTokens: 2440000, cost: 63.11, qpmLimit: 10, concurrencyLimit: 2, dailyTokenQuota: 500000, todayTokens: 498120, status: 1 },
    { keyId: 3, keyName: '已删除密钥 #3', maskedPrefix: null, memberId: 8, memberName: '鲍勃', appId: 7, appName: 'app-7', requestCount: 2, successCount: 2, totalTokens: 60, cost: 0.5, qpmLimit: null, concurrencyLimit: null, dailyTokenQuota: null, todayTokens: 0, status: null },
  ],
};

beforeEach(() => {
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_m: string, path: string, body?: unknown) => {
    if (path === '/stats/trend') return Promise.resolve([]);
    if (path === '/stats/by-model' || path === '/stats/by-channel') return Promise.resolve([]);
    if (path === '/stats/cost') return Promise.resolve({ total: 0, rows: [] });
    if (path === '/teams/page') return Promise.resolve({ total: 2, records: [{ id: 2, name: '数据组' }, { id: 9, name: '平台组' }] });
    if (path === '/stats/by-team') return Promise.resolve(teamRows);
    if (path === '/stats/by-member') return Promise.resolve(body && (body as { teamId?: number }).teamId === 9 ? [] : memberRows);
    if (path === '/stats/by-key') return Promise.resolve(keyPage);
    return Promise.resolve({});
  });
});

describe('Stats · 批3a 签化', () => {
  it('renders governance tabs', async () => {
    render(<Stats />);
    await waitFor(() => expect(screen.getByText('总览')).toBeInTheDocument());
    expect(screen.getByText('团队')).toBeInTheDocument();
    expect(screen.getByText('成员')).toBeInTheDocument();
    expect(screen.getByText('密钥')).toBeInTheDocument();
  });

  it('team tab loads by-team rows', async () => {
    render(<Stats />);
    fireEvent.click(screen.getByText('团队'));
    await waitFor(() => expect(screen.getByText('数据组')).toBeInTheDocument());
    expect((api as Mock).mock.calls.some((c) => c[1] === '/stats/by-team')).toBe(true);
  });

  it('drill from team row to scoped member tab', async () => {
    render(<Stats />);
    fireEvent.click(screen.getByText('团队'));
    await waitFor(() => screen.getByText('数据组'));
    fireEvent.click(screen.getByText('数据组'));
    await waitFor(() => expect((api as Mock).mock.calls.some(
      (c) => c[1] === '/stats/by-member' && (c[2] as { teamId?: number })?.teamId === 2)).toBe(true));
    expect(await screen.findByText('爱丽丝')).toBeInTheDocument();
  });

  it('alloc tab renders rows, bucket and total', async () => {
    (api as Mock).mockImplementation((...a: unknown[]) => {
      if (a[1] === '/stats/allocation') return Promise.resolve({
        rows: [
          { targetId: 2, targetName: '数据组', parentName: null, requestCount: 4, successCount: 4, totalTokens: 48, cost: 1, ratio: 0.5556 },
          { targetId: 9, targetName: '平台组', parentName: null, requestCount: 2, successCount: 2, totalTokens: 24, cost: 0.5, ratio: 0.2778 },
        ],
        unattributed: { targetId: null, targetName: '未归因', parentName: null, requestCount: 1, successCount: 1, totalTokens: 12, cost: 0.3, ratio: 0.1667 },
        total: { targetId: null, targetName: '合计', parentName: null, requestCount: 7, successCount: 7, totalTokens: 84, cost: 1.8, ratio: 1 },
      });
      return Promise.resolve([]);
    });
    render(<Stats />);
    fireEvent.click(screen.getByText('成本分摊'));
    await waitFor(() => expect(screen.getByText('数据组')).toBeInTheDocument());
    expect(screen.getByText('未归因')).toBeInTheDocument();
    expect(screen.getByText('合计')).toBeInTheDocument();
    expect((api as Mock).mock.calls.some((c) => c[1] === '/stats/allocation' && (c[2] as { groupBy?: string }).groupBy === 'TEAM')).toBe(true);
  });

  it('budget tab loads budgets/page and shows lamps', async () => {
    (api as Mock).mockImplementation((_m: string, path: string) => {
      if (path === '/budgets/page') return Promise.resolve({ total: 1, records: [
        { targetType: 'TEAM', targetId: 2, targetName: '数据组', budgetLimit: 100, alertPct: 80, hardStop: true, monthUsed: 118.6, ratio: 1.186, status: 'OVER', month: '2026-12' },
      ] });
      return Promise.resolve([]);
    });
    render(<Stats />);
    fireEvent.click(screen.getByText('预算'));
    await waitFor(() => expect(screen.getByText('数据组')).toBeInTheDocument());
    expect(screen.getAllByText('超支').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText(/118\.60 \/ 118\.6%/)).toBeInTheDocument();
  });

  it('key tab shows limits, deleted fallback and pager total', async () => {
    render(<Stats />);
    fireEvent.click(screen.getByText('密钥'));
    await waitFor(() => expect(screen.getByText('ci-bot')).toBeInTheDocument());
    expect(screen.getByText('sk-llm-3fA91…2345')).toBeInTheDocument();
    expect(screen.getByText(/10\/2\/500k/)).toBeInTheDocument();
    expect(screen.getByText('已删除密钥 #3')).toBeInTheDocument();
    expect(screen.getByText(/共 2 条/)).toBeInTheDocument();
  });
});
