import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { App as AntApp } from 'antd';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({
  default: vi.fn(),
  downloadFile: vi.fn().mockResolvedValue(undefined),
}));
import api, { downloadFile } from '../api/client';
import Audit from './Audit';

const rows = [
  {
    id: 11, createdAt: '2026-12-26T09:41:22.318', actorName: 'admin', actorKind: 'MEMBER', actorMemberId: 1,
    action: 'create_app', resourceType: 'app', resourceId: 'app:2', summaryBrief: '{"name":"gated-key"}',
    result: 'OK', code: null, traceId: 't-20261226-3f21ab',
  },
  {
    id: 12, createdAt: '2026-12-26T09:38:10.774', actorName: 'system:startup-seed', actorKind: 'SYSTEM', actorMemberId: null,
    action: 'login_fail', resourceType: 'auth', resourceId: 'admin', summaryBrief: 'ip=10.2.3.4 第 3/5 次失败',
    result: 'FAIL', code: 'BIZ-7004', traceId: null,
  },
];

beforeEach(() => {
  (api as Mock).mockReset();
  (downloadFile as Mock).mockClear();
  (api as Mock).mockImplementation((_m: string, path: string) => {
    if (path === '/audit/page') return Promise.resolve({ records: rows, total: 2 });
    if (path === '/audit/detail') {
      return Promise.resolve({ ...rows[0], summary: '{"name":"gated-key","plaintext":"••••"}', clientIp: '1.2.3.4', reqId: 'r-1' });
    }
    return Promise.resolve({});
  });
});

function renderAudit() {
  return render(<AntApp><Audit /></AntApp>);
}

describe('Audit · 批4 操作审计页', () => {
  it('renders rows with result color and SYSTEM badge', async () => {
    renderAudit();
    await waitFor(() => expect(screen.getAllByText('create_app').length).toBeGreaterThan(0));
    // 结果色标
    expect(screen.getByText('成功')).toBeInTheDocument();
    expect(screen.getByText('失败')).toBeInTheDocument();
    // SYSTEM 徽标（机器人图标+作业名）
    expect(screen.getByText('system:startup-seed')).toBeInTheDocument();
    expect(document.querySelectorAll('i.fa-robot').length).toBeGreaterThan(0);
    // traceId 有值/无值两态
    expect(screen.getByText('t-20261226-3f21ab')).toBeInTheDocument();
    // US4：认证动作中文标签
    expect(screen.getByText('登录失败')).toBeInTheDocument();
  });

  it('click row opens detail with masked full summary', async () => {
    renderAudit();
    await waitFor(() => screen.getAllByText('create_app')[0]);
    fireEvent.click(screen.getAllByText('create_app')[0]);
    await waitFor(() => expect(screen.getByText(/审计明细 · create_app #11/)).toBeInTheDocument());
    // 明细=掩码后全文（非摘要）
    expect(screen.getByText('{"name":"gated-key","plaintext":"••••"}')).toBeInTheDocument();
    expect(screen.getByText(/1\.2\.3\.4/)).toBeInTheDocument();
  });

  it('filter change re-queries with params', async () => {
    renderAudit();
    await waitFor(() => expect(api).toHaveBeenCalledWith('POST', '/audit/page', expect.objectContaining({ page: 1 })));
    const input = screen.getByPlaceholderText('操作者');
    fireEvent.change(input, { target: { value: 'admin' } });
    await waitFor(() => expect(api).toHaveBeenLastCalledWith('POST', '/audit/page',
      expect.objectContaining({ actor: 'admin', page: 1 })));
  });

  it('export button calls signed download', async () => {
    renderAudit();
    await waitFor(() => screen.getAllByText('create_app')[0]);
    fireEvent.click(screen.getByText('导出 CSV'));
    await waitFor(() => expect(downloadFile).toHaveBeenCalledTimes(1));
    expect(String((downloadFile as Mock).mock.calls[0][0])).toContain('/audit/export.csv');
  });
});
