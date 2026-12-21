import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { App as AntdApp } from 'antd';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import IdentitySources from './IdentitySources';
import api from '../api/client';

/**
 * US6 身份源页（前端）：三家卡片渲染/保存流凭据留空保持现值/立即同步报告计数入历史表。
 */
vi.mock('../api/client', () => ({ default: vi.fn() }));

const mockedApi = api as unknown as ReturnType<typeof vi.fn>;

beforeEach(() => {
  mockedApi.mockReset();
  mockedApi.mockImplementation(async (method: string, path: string) => {
    if (path === '/identity-sources/page') {
      return [
        { id: 1, type: 'FEISHU', enabled: true, configured: true, credentialMasked: 'cli_a1••••••••', syncIntervalMinutes: 30, lastSyncAt: '2026-12-21T22:40:03' },
        { id: 2, type: 'WECOM', enabled: false, configured: false, credentialMasked: '', syncIntervalMinutes: 0, lastSyncAt: null },
      ];
    }
    if (path === '/identity-sources/sync-runs/page') {
      return {
        total: 1,
        records: [{
          id: 11, sourceType: 'FEISHU', triggerType: 'MANUAL', status: 'OK',
          deptAdded: 2, deptDisabled: 0, memberAdded: 35, memberUpdated: 8,
          memberDisabled: 1, keysDisabled: 3, message: '同步完成',
          startedAt: '2026-12-21T22:40:03.100', finishedAt: '2026-12-21T22:40:05.500',
        }],
      };
    }
    if (path === '/identity-sources/save') {
      return { id: 1, type: 'FEISHU', enabled: true, configured: true, credentialMasked: 'cli_a1••••••••', syncIntervalMinutes: 30, lastSyncAt: null };
    }
    if (path === '/identity-sources/sync') {
      return {
        id: 12, sourceType: 'FEISHU', triggerType: 'MANUAL', status: 'OK',
        deptAdded: 1, deptDisabled: 0, memberAdded: 12, memberUpdated: 0,
        memberDisabled: 0, keysDisabled: 0, message: '同步完成',
        startedAt: '2026-12-21T23:10:00.000', finishedAt: '2026-12-21T23:10:01.400',
      };
    }
    if (path === '/identity-sources/test') return { ok: true, message: '连通正常', code: null };
    return [];
  });
});

function renderPage() {
  return render(
    <MemoryRouter>
      <AntdApp>
        <IdentitySources />
      </AntdApp>
    </MemoryRouter>,
  );
}

describe('IdentitySources · US6 身份源页', () => {
  it('renders three provider cards with masked credential and unconfigured state', async () => {
    renderPage();
    // 三家卡固定渲染（未配置的钉钉显示占位态）
    expect(await screen.findByText('飞书')).toBeTruthy();
    expect(screen.getByText('企业微信')).toBeTruthy();
    expect(screen.getByText('钉钉')).toBeTruthy();
    // 已配置卡显示掩码；未配置源（企微/钉钉）显示占位态
    expect(screen.getByText(/cli_a1/)).toBeTruthy();
    expect(screen.getAllByText('未配置').length).toBe(2);
  });

  it('save flow sends empty credential object when secret left blank', async () => {
    renderPage();
    const cfgButtons = await screen.findAllByRole('button', { name: /配置|去配置/ });
    fireEvent.click(cfgButtons[0]); // 飞书卡（已配置 → 「配置」）
    expect(await screen.findByText(/留空 = 保持现值/)).toBeTruthy();
    fireEvent.click(await screen.findByRole('button', { name: /保\s*存/ }));
    await waitFor(() => {
      const call = mockedApi.mock.calls.find(([m, p]) => m === 'POST' && p === '/identity-sources/save');
      expect(call).toBeTruthy();
      // 凭据留空 → 空对象（后端语义：保持现值）
      expect(call?.[2]).toEqual(expect.objectContaining({ type: 'FEISHU', credential: {} }));
    });
  });

  it('manual sync prepends run report counts into history table', async () => {
    renderPage();
    // 历史表初始行
    expect(await screen.findByText('+35')).toBeTruthy();
    fireEvent.click(screen.getAllByRole('button', { name: /立即同步/ })[0]);
    // 同步完成后新报告行入表（memberAdded=12）
    expect(await screen.findByText('+12')).toBeTruthy();
    expect(mockedApi).toHaveBeenCalledWith('POST', '/identity-sources/sync', expect.objectContaining({ type: 'FEISHU' }));
  });
});
