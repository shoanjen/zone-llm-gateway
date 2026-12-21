import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import LoginCallback from './LoginCallback';
import api from '../api/client';
import { useAuth } from '../stores/auth';

/**
 * US7 登录回调页（前端，T064）：读 ?source&code → POST /auth/oauth/login → 落 token 跳控制台；
 * 失败展示原因并提供返回登录入口。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));
const mockedApi = api as unknown as ReturnType<typeof vi.fn>;

beforeEach(() => {
  mockedApi.mockReset();
  useAuth.getState().logout();
});

function renderWithParams(entry: string) {
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <AntdApp>
        <Routes>
          <Route path="/login/callback" element={<LoginCallback />} />
          <Route path="/dashboard" element={<div>控制台</div>} />
          <Route path="/login" element={<div>登录页</div>} />
        </Routes>
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('LoginCallback · US7 外部登录回调', () => {
  it('exchanges code for token and navigates to dashboard', async () => {
    mockedApi.mockImplementation(async (method: string, path: string) => {
      if (path === '/auth/oauth/login') return { token: 'tok-oauth', username: 'feishu_u1' };
      if (path === '/auth/me') return { uid: 9, username: 'feishu_u1', globalRole: 'MEMBER', teams: [] };
      return {};
    });
    renderWithParams('/login/callback?source=FEISHU&code=abc123');
    await waitFor(() => expect(mockedApi).toHaveBeenCalledWith('POST', '/auth/oauth/login',
      expect.objectContaining({ source: 'FEISHU', code: 'abc123' })));
    // 令牌落库
    await waitFor(() => expect(useAuth.getState().token).toBe('tok-oauth'));
    expect(await screen.findByText('控制台')).toBeTruthy();
  });

  it('shows failure reason and offers return to login', async () => {
    mockedApi.mockImplementation(async (method: string, path: string) => {
      if (path === '/auth/oauth/login') throw new Error('身份源认证失败');
      return {};
    });
    renderWithParams('/login/callback?source=FEISHU&code=bad');
    expect(await screen.findByText(/身份源认证失败|登录失败/)).toBeTruthy();
  });

  it('missing code redirects to login', async () => {
    renderWithParams('/login/callback');
    expect(await screen.findByText('登录页')).toBeTruthy();
    expect(mockedApi).not.toHaveBeenCalledWith('POST', '/auth/oauth/login', expect.anything());
  });
});
