import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Setup from './Setup';
import api from '../api/client';

/**
 * US4 初始化向导（前端）：三步流渲染/步骤一建号即登录/步骤二可跳过（无外网环境）。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));

const mockedApi = api as unknown as ReturnType<typeof vi.fn>;

beforeEach(() => {
  mockedApi.mockReset();
  mockedApi.mockImplementation(async (method: string, path: string) => {
    if (path === '/setup/status') return { initialized: false, identitySourcesEnabled: [] };
    if (path === '/setup/admin') return { token: 'tok-1', username: 'wizadmin' };
    if (path === '/setup/identity-source') return { id: 1, type: 'FEISHU', enabled: true, credentialMasked: '••••' };
    if (path === '/auth/me') return { uid: 1, username: 'wizadmin', name: '向导管理员', globalRole: 'PLATFORM_ADMIN', teams: [] };
    return [];
  });
  localStorage.setItem('gw_token', ''); // 向导免登录态语义：status 端点仅签名
});

function renderSetup() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <Setup />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('Setup · US4 初始化向导', () => {
  it('renders step 1 with admin form', async () => {
    renderSetup();
    expect((await screen.findAllByText(/创建第一个超级管理员/)).length).toBeGreaterThan(0);
    expect(screen.getByText(/登录账号/)).toBeTruthy();
    expect(screen.getByText(/初始密码/)).toBeTruthy();
  });

  it('advances to identity source step after admin creation', async () => {
    renderSetup();
    fireEvent.change(await screen.findByPlaceholderText('wizadmin'), { target: { value: 'wizadmin' } });
    fireEvent.change(screen.getByPlaceholderText('8–72 字节'), { target: { value: 'passw0rd1' } });
    fireEvent.click(screen.getByRole('button', { name: /创建并继续/ }));
    expect(await screen.findByText(/配置外部身份源/)).toBeTruthy();
    expect(mockedApi).toHaveBeenCalledWith('POST', '/setup/admin', expect.objectContaining({ username: 'wizadmin' }));
  });

  it('step 2 offers skip path without external network', async () => {
    renderSetup();
    fireEvent.change(await screen.findByPlaceholderText('wizadmin'), { target: { value: 'wizadmin' } });
    fireEvent.change(screen.getByPlaceholderText('8–72 字节'), { target: { value: 'passw0rd1' } });
    fireEvent.click(screen.getByRole('button', { name: /创建并继续/ }));
    const skip = await screen.findByRole('button', { name: /跳过.*本地账号/ });
    expect(skip).toBeTruthy();
  });
});
