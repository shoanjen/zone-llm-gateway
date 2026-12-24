import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { App as AntApp } from 'antd';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn() }));
import api from '../api/client';
import Approvals from './Approvals';

const rows = [
  { id: 1, type: 'KEY_ISSUE', appId: 50, appName: '审批项目', teamId: 1, applicantMemberId: 70, applicantName: '爱丽丝', status: 'PENDING', claimed: false, payload: { name: 'gated-key', qpmLimit: 10 }, approverName: null, decidedAt: null, rejectReason: null, claimExpireAt: null, createdAt: '2026-12-23T10:00:00' },
  { id: 2, type: 'QUOTA_INCREASE', appId: 50, appName: '审批项目', teamId: 1, applicantMemberId: 70, applicantName: '爱丽丝', status: 'PENDING', claimed: false, payload: { field: 'MONTHLY_QUOTA', currentValue: 1000000, desiredValue: 3000000, reason: '新业务' }, approverName: null, decidedAt: null, rejectReason: null, claimExpireAt: null, createdAt: '2026-12-23T09:00:00' },
];

beforeEach(() => {
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_m: string, path: string) => {
    if (path === '/approvals/page') return Promise.resolve({ records: rows, total: 2 });
    if (path === '/approvals/pending-count') return Promise.resolve({ count: 2 });
    return Promise.resolve({});
  });
});

describe('Approvals · 批3b', () => {
  it('renders pending list with payload contrast', async () => {
    render(<AntApp><Approvals /></AntApp>);
    await waitFor(() => expect(screen.getAllByText('爱丽丝').length).toBe(2));
    expect(screen.getByText(/1,000,000/)).toBeInTheDocument();
    expect(screen.getByText(/3,000,000/)).toBeInTheDocument();
  });

  it('approve posts id and refreshes', async () => {
    render(<AntApp><Approvals /></AntApp>);
    await waitFor(() => screen.getAllByText('爱丽丝')[0]);
    fireEvent.click(screen.getAllByTitle('批准')[0]);
    // 确认弹层（主按钮=确认批准）
    await waitFor(() => expect(document.querySelector('.ant-modal-footer .ant-btn-primary')).toBeTruthy());
    fireEvent.click(document.querySelector('.ant-modal-footer .ant-btn-primary') as HTMLElement);
    await waitFor(() => expect((api as Mock).mock.calls.some((c) => c[1] === '/approvals/approve' && c[2]?.id === 1)).toBe(true));
  });

  it('tab and type filters re-fetch with params', async () => {
    render(<AntApp><Approvals /></AntApp>);
    await waitFor(() => screen.getAllByText('爱丽丝')[0]);
    // 初始：待批 Tab → status=PENDING
    await waitFor(() => expect((api as Mock).mock.calls.some((c) => c[1] === '/approvals/page' && c[2]?.status === 'PENDING')).toBe(true));
    // 切「已处理」→ status 不再限定
    fireEvent.click(screen.getByText('已处理'));
    await waitFor(() => expect((api as Mock).mock.calls.some((c) => c[1] === '/approvals/page' && c[2]?.status === undefined)).toBe(true));
    // 类型筛选（antd Select：mousedown 展开后点选项）→ type=QUOTA_INCREASE
    fireEvent.mouseDown(document.querySelector('.ant-select-selector') as HTMLElement);
    const opt = await waitFor(() => {
      const o = [...document.querySelectorAll('.ant-select-item-option')].find((el) => el.textContent === '提额');
      if (!o) throw new Error('option not found');
      return o as HTMLElement;
    });
    fireEvent.click(opt);
    await waitFor(() => expect((api as Mock).mock.calls.some((c) => c[1] === '/approvals/page' && c[2]?.type === 'QUOTA_INCREASE')).toBe(true));
  });

  it('reject requires reason', async () => {
    render(<AntApp><Approvals /></AntApp>);
    await waitFor(() => screen.getAllByText('爱丽丝')[0]);
    fireEvent.click(screen.getAllByTitle('驳回')[0]);
    await waitFor(() => screen.getByText(/驳回理由/));
    const ok = [...document.querySelectorAll('.ant-modal button')].find((b) => b.textContent?.replace(/\s/g, '') === '确认驳回');
    fireEvent.click(ok as HTMLElement);
    await waitFor(() => expect((api as Mock).mock.calls.some((c) => c[1] === '/approvals/reject')).toBe(false), { timeout: 800 });
  });
});
