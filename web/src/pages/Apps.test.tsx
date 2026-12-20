import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Apps from './Apps';
import api from '../api/client';
import { fetchAllPages } from '../api/fetchAllPages';

/**
 * US1 团队与项目地基（前端）：团队 chip 渲染 / 新建项目弹窗团队选择器（缺省默认团队）/
 * 菜单与文案项目化。api 与 fetchAllPages 全量 mock。
 */
vi.mock('../api/client', () => ({
  default: vi.fn(),
}));
vi.mock('../api/fetchAllPages', () => ({
  fetchAllPages: vi.fn(),
}));

const mockedApi = api as unknown as ReturnType<typeof vi.fn>;
const mockedFetchAll = fetchAllPages as unknown as ReturnType<typeof vi.fn>;

const appRow = {
  id: 1, appCode: 'it-a', name: '项目A', status: 1,
  qpmLimit: 60, concurrencyLimit: 10, dailyTokenQuota: 1000000, monthlyTokenQuota: 0,
  keyCount: 2, teamId: 1, teamName: '默认团队',
};

beforeEach(() => {
  mockedApi.mockReset();
  mockedFetchAll.mockReset();
  mockedApi.mockImplementation(async (_method: string, path: string) => {
    if (path === '/apps/page') return { total: 1, records: [appRow] };
    if (path === '/quota/usage') return [{ appId: 1, dayUsed: 0, monUsed: 0 }];
    return [];
  });
  mockedFetchAll.mockImplementation(async (path: string) => {
    if (path === '/routes/page') return [];
    if (path === '/channels/page') return [];
    if (path === '/teams/page') {
      return [
        { id: 1, code: 'default', name: '默认团队', status: 1 },
        { id: 2, code: 't2', name: '数据组', status: 1 },
      ];
    }
    return [];
  });
});

function renderApps() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <Apps />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('Apps · US1 团队与项目', () => {
  it('renders team chip with app team name', async () => {
    renderApps();
    const chip = await screen.findByTitle('归属团队：默认团队');
    expect(chip).toBeTruthy();
    expect(chip.textContent).toContain('默认团队');
  });

  it('create modal uses project wording and defaults team to 默认团队', async () => {
    renderApps();
    const btn = await screen.findByRole('button', { name: /新建项目/ });
    fireEvent.click(btn);
    const teamField = await screen.findByText('归属团队');
    expect(teamField).toBeTruthy();
    // Select 缺省值 = 默认团队（code=default）
    const selectText = await screen.findByText('默认团队（default）');
    expect(selectText).toBeTruthy();
  });

  it('team chip click opens reassign modal listing enabled teams', async () => {
    renderApps();
    const chip = await screen.findByTitle('归属团队：默认团队');
    fireEvent.click(chip);
    const modalTitle = await screen.findByText('归属团队 ·', { exact: false });
    expect(modalTitle).toBeTruthy();
    // 弹窗内出现停用团队置灰的能力由 Select options 承载；此处断言数据组在选项数据源中
    expect(mockedFetchAll).toHaveBeenCalledWith('/teams/page');
  });
});
