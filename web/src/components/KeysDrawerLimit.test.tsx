import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { App as AntApp } from 'antd';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn() }));
import api from '../api/client';
import KeysDrawer from './KeysDrawer';

const app = { id: 1, appCode: 'demo', name: '演示', status: 1, qpmLimit: 60, monthlyTokenQuota: 3000000 };

beforeEach(() => {
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_m: string, path: string) => {
    if (path === '/apps/keys/page') return Promise.resolve({
      total: 2,
      records: [
        { id: 9, appId: 1, name: 'ci-bot', keyDisplay: 'sk-llm-3fA91…2345', status: 1, qpmLimit: 10, concurrencyLimit: 2, dailyTokenQuota: 500000 },
        { id: 8, appId: 1, name: 'prod-key', keyDisplay: 'sk-llm-8cQ2…1122', status: 1, qpmLimit: null, concurrencyLimit: null, dailyTokenQuota: null },
      ],
    });
    return Promise.resolve({ records: [] });
  });
});

describe('KeysDrawer · 批3a 限额', () => {
  it('shows limits column with unset badge', async () => {
    render(<AntApp><KeysDrawer app={app} routes={[]} open onClose={() => {}} onIssue={() => {}} onBind={() => {}} onChanged={() => {}} /></AntApp>);
    await waitFor(() => expect(screen.getByText('ci-bot')).toBeInTheDocument());
    expect(screen.getByText('10/2/500k')).toBeInTheDocument();
    expect(screen.getByText('不设限')).toBeInTheDocument();
  });

  it('edit modal prefills current and saves nulls when cleared', async () => {
    render(<AntApp><KeysDrawer app={app} routes={[]} open onClose={() => {}} onIssue={() => {}} onBind={() => {}} onChanged={() => {}} /></AntApp>
      );
    await waitFor(() => screen.getByText('ci-bot'));
    fireEvent.click(screen.getAllByTitle('编辑限额')[0]);
    const qpm = await screen.findByDisplayValue('10');
    fireEvent.change(qpm, { target: { value: '' } });
    const ok = await screen.findByRole('button', { name: '保 存' }).catch(async () => {
      await screen.findByText('保 存');
      return screen.getByText('保 存').closest('button') as HTMLElement;
    });
    fireEvent.click(ok);
    await waitFor(() => expect((api as Mock).mock.calls.some(
      (c) => c[1] === '/keys/limit' && c[2]?.id === 9 && c[2]?.qpmLimit === null)).toBe(true));
  });
});
