import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Members from './Members';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

/**
 * US2 成员名册（前端）：成员表格渲染 / 停用确认弹层带密钥计数 / 团队 Tab 切换 /
 * 新建成员弹窗字段。api 与 fetchAllPages 全量 mock。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));
vi.mock('../api/fetchAllPages', () => ({ fetchAllPages: vi.fn() }));

const mockedApi = api as unknown as ReturnType<typeof vi.fn>;
const mockedFetchAll = fetchAllPages as unknown as ReturnType<typeof vi.fn>;

const alice = {
  id: 7, username: 'alice', name: '爱丽丝', phone: '13800000001', email: 'alice@corp.dev',
  globalRole: 'MEMBER', status: 1, source: 'LOCAL', lastLoginAt: '2026-12-19T18:40:00',
  keyCount: 3, teams: [{ teamId: 1, teamName: '默认团队', teamRole: 'MEMBER' }],
};

beforeEach(() => {
  mockedApi.mockReset();
  mockedFetchAll.mockReset();
  mockedApi.mockImplementation(async (_m: string, path: string) => {
    if (path === '/members/page') return { total: 1, records: [alice] };
    return [];
  });
  mockedFetchAll.mockImplementation(async (path: string) => {
    if (path === '/teams/page') {
      return [
        { id: 1, code: 'default', name: '默认团队', status: 1, source: 'LOCAL', memberCount: 1, projectCount: 1 },
        { id: 2, code: 't2', name: '数据组', status: 1, source: 'LOCAL', memberCount: 0, projectCount: 0 },
      ];
    }
    return [];
  });
});

function renderMembers() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <Members />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('Members · US2 成员名册', () => {
  it('renders member rows with role pill and team pills', async () => {
    renderMembers();
    expect(await screen.findByText('爱丽丝')).toBeTruthy();
    expect(screen.getByText('alice')).toBeTruthy();
    expect(screen.getByText('默认团队')).toBeTruthy();
    expect(screen.getByText('3')).toBeTruthy(); // 密钥数
  });

  it('disable confirm modal states cascading key count', async () => {
    renderMembers();
    const btn = await screen.findByTitle('停用（其名下密钥将同步停用、会话将被踢下线）');
    fireEvent.click(btn);
    const warn = await screen.findByText(/3/, { selector: '.warn-strip b' });
    expect(warn).toBeTruthy();
    expect(screen.getByText(/不会自动恢复/)).toBeTruthy();
  });

  it('team tab switches to team table', async () => {
    renderMembers();
    fireEvent.click(screen.getByRole('button', { name: '团队' }));
    expect(await screen.findByText('数据组')).toBeTruthy();
    expect(screen.getByText('default')).toBeTruthy();
  });

  it('create member modal shows merge-key hint', async () => {
    renderMembers();
    fireEvent.click(await screen.findByRole('button', { name: /新建成员/ }));
    expect((await screen.findAllByText(/账号合并识别键/)).length).toBeGreaterThan(0);
  });
});
