import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Login from './Login';
import api from '../api/client';

/**
 * US7 登录页身份源按钮（前端，T064）：GET /auth/identity-sources 有 authorizeUrl 时渲染按钮，
 * 无启用源（或无 URL）时不渲染——不影响本地账号登录。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));
const mockedApi = api as unknown as ReturnType<typeof vi.fn>;

beforeEach(() => {
  mockedApi.mockReset();
});

function renderLogin() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <Login />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('Login · US7 身份源按钮', () => {
  it('renders provider buttons when authorizeUrl present', async () => {
    mockedApi.mockImplementation(async (method: string, path: string) => {
      if (path === '/auth/identity-sources') {
        return [{ type: 'FEISHU', enabled: true, authorizeUrl: 'https://open.feishu.cn/authorize?x=1' }];
      }
      if (path === '/setup/status') return { initialized: true };
      return {};
    });
    renderLogin();
    await waitFor(() => expect(screen.getByText(/飞书/)).toBeTruthy());
  });

  it('hides provider section when none enabled', async () => {
    mockedApi.mockImplementation(async (method: string, path: string) => {
      if (path === '/auth/identity-sources') return [];
      if (path === '/setup/status') return { initialized: true };
      return {};
    });
    renderLogin();
    // 本地登录表单仍在（提交按钮）
    expect(await screen.findByRole('button', { name: /登录控制台/ })).toBeTruthy();
    expect(screen.queryByText(/飞书|企业微信|钉钉/)).toBeNull();
  });
});
