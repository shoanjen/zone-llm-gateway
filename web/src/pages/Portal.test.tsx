import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Portal from './Portal';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

/**
 * US5 自助门户（前端）：概览卡渲染/签发弹窗项目选择器范围/模型目录表。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));
vi.mock('../api/fetchAllPages', () => ({ fetchAllPages: vi.fn() }));

const mockedApi = api as unknown as ReturnType<typeof vi.fn>;
const mockedFetchAll = fetchAllPages as unknown as ReturnType<typeof vi.fn>;

beforeEach(() => {
  mockedApi.mockReset();
  mockedFetchAll.mockReset();
  mockedApi.mockImplementation(async (method: string, path: string) => {
    if (path === '/portal/overview') {
      return {
        keyCount: 2,
        projects: [{ id: 1, name: '门户项目一', dailyTokenQuota: 1000000, monthlyTokenQuota: 0 }],
      };
    }
    if (path === '/portal/keys/page') {
      return {
        total: 1,
        records: [{ id: 5, appId: 1, name: 'self-key', keyDisplay: 'skllm…a1b2', status: 1, ownerDisplay: '爱丽丝' }],
      };
    }
    if (path === '/portal/models') {
      return [{ alias: 'demo-chat', name: '演示链', capability: 'chat', contextLength: 128000 }];
    }
    if (path === '/portal/keys/issue') return { mode: 'ISSUED', key: { id: 6, name: 'self-key', keyDisplay: 'skllm…ew', plaintext: 'sk-llm-new' } };
    if (path === '/portal/approvals/mine') return { total: 0, records: [] };
    if (path === '/portal/projects') return [{ id: 1, name: '门户项目一', teamName: '默认团队' }];
    return [];
  });
  mockedFetchAll.mockImplementation(async (path: string) => {
    if (path === '/portal/projects') {
      return [{ id: 1, name: '门户项目一', teamName: '默认团队' }];
    }
    if (path === '/members/page') return [{ id: 7, username: 'alice', name: '爱丽丝' }];
    return [];
  });
});

function renderPortal() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <Portal />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('Portal · US5 自助门户', () => {
  it('renders overview cards with key count and quota', async () => {
    renderPortal();
    expect(await screen.findByText(/配额/)).toBeTruthy();
    const projectCards = await screen.findAllByText(/门户项目一/);
    expect(projectCards.length).toBeGreaterThan(0);
  });

  it('renders key table with one-time issue modal', async () => {
    renderPortal();
    expect(await screen.findByText('self-key')).toBeTruthy();
    const issueBtn = screen.getByRole('button', { name: /签发密钥/ });
    fireEvent.click(issueBtn);
    expect(await screen.findByText(/归属项目/)).toBeTruthy();
  });

  it('renders model catalog with capability', async () => {
    renderPortal();
    expect(await screen.findByText('demo-chat')).toBeTruthy();
    expect(screen.getAllByText(/chat/).length).toBeGreaterThan(0);
  });
});

/** 批 3b：签发门槛分流提示 / 我的申请领取一次性明文 / 提额入口前端校验 */
describe('Portal · 批3b 审批联动', () => {
  const mineRow = {
    id: 9, type: 'KEY_ISSUE', appId: 1, appName: '门户项目一', status: 'APPROVED', claimed: false,
    payload: { name: 'gated-key' }, rejectReason: null, claimExpireAt: '2026-12-30T10:00:00',
    createdAt: '2026-12-23T10:00:00', decidedAt: '2026-12-23T12:00:00',
  };

  it('issue gate open → REQUEST 提示且无明文弹窗', async () => {
    mockedApi.mockImplementation(async (_m: string, path: string) => {
      if (path === '/portal/overview') return { keyCount: 0, projects: [{ id: 1, name: '门户项目一', dailyTokenQuota: 0, monthlyTokenQuota: 0 }] };
      if (path === '/portal/keys/page') return { total: 0, records: [] };
      if (path === '/portal/approvals/mine') return { total: 0, records: [] };
      if (path === '/portal/projects') return [{ id: 1, name: '门户项目一', teamName: null }];
      if (path === '/portal/keys/issue') return { mode: 'REQUEST', requestId: 9, message: null };
      return [];
    });
    renderPortal();
    fireEvent.click(await screen.findByRole('button', { name: /签发密钥/ }));
    fireEvent.change(await screen.findByPlaceholderText('my-key'), { target: { value: 'gated-key' } });
    fireEvent.click(document.querySelector('.ant-modal-footer .ant-btn-primary') as HTMLElement);
    await waitFor(() => expect(mockedApi.mock.calls.some((c) => c[1] === '/portal/keys/issue')).toBe(true));
    expect(await screen.findByText(/已提交接入申请/)).toBeTruthy();
    expect(screen.queryByText(/签发成功/)).toBeNull();
  });

  it('我的申请：已批接入单一次性领取明文', async () => {
    mockedApi.mockImplementation(async (_m: string, path: string) => {
      if (path === '/portal/overview') return { keyCount: 0, projects: [] };
      if (path === '/portal/keys/page') return { total: 0, records: [] };
      if (path === '/portal/approvals/mine') return { total: 1, records: [mineRow] };
      if (path === '/portal/projects') return [];
      if (path === '/portal/approvals/claim') return { id: 30, name: 'gated-key', keyDisplay: 'skllm…gk', plaintext: 'sk-llm-claim-once' };
      return [];
    });
    renderPortal();
    fireEvent.click(await screen.findByRole('button', { name: /领取密钥/ }));
    await waitFor(() => expect(mockedApi.mock.calls.some((c) => c[1] === '/portal/approvals/claim' && c[2]?.id === 9)).toBe(true));
    expect(await screen.findByText('sk-llm-claim-once')).toBeTruthy();
  });

  it('提额入口：目标≤现值拒绝提交，合法值 POST quota-submit', async () => {
    mockedApi.mockImplementation(async (_m: string, path: string) => {
      if (path === '/portal/overview') return { keyCount: 0, projects: [{ id: 1, name: '门户项目一', dailyTokenQuota: 1000000, monthlyTokenQuota: 1000000 }] };
      if (path === '/portal/keys/page') return { total: 0, records: [] };
      if (path === '/portal/approvals/mine') return { total: 0, records: [] };
      if (path === '/portal/projects') return [{ id: 1, name: '门户项目一', teamName: null }];
      return [];
    });
    renderPortal();
    fireEvent.click(await screen.findByText('申请提额'));
    fireEvent.change(await screen.findByPlaceholderText('如 3000000'), { target: { value: '500000' } });
    fireEvent.change(screen.getByPlaceholderText(/新业务上线/), { target: { value: '扩容' } });
    fireEvent.click(document.querySelector('.ant-modal-footer .ant-btn-primary') as HTMLElement);
    expect(await screen.findByText(/目标值须大于现值/)).toBeTruthy();
    await waitFor(() => expect(mockedApi.mock.calls.some((c) => c[1] === '/approvals/quota-submit')).toBe(false));
    fireEvent.change(screen.getByPlaceholderText('如 3000000'), { target: { value: '3000000' } });
    fireEvent.click(document.querySelector('.ant-modal-footer .ant-btn-primary') as HTMLElement);
    await waitFor(() => expect(mockedApi.mock.calls.some((c) => c[1] === '/approvals/quota-submit'
      && c[2]?.appId === 1 && c[2]?.field === 'MONTHLY_QUOTA' && c[2]?.desiredValue === 3000000 && c[2]?.reason === '扩容')).toBe(true));
  });
});
