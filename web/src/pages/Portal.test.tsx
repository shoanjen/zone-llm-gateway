import { render, screen, fireEvent } from '@testing-library/react';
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
    if (path === '/portal/keys/issue') return { plaintext: 'sk-llm-new' };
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
