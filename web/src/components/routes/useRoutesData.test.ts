import { describe, it, expect, vi, beforeEach } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import type { Mock } from 'vitest';

vi.mock('../../api/client', () => ({ default: vi.fn() }));
import api from '../../api/client';
import { useRoutesData } from './useRoutesData';

const routesPage = {
  total: 2,
  records: [
    { id: 1, alias: 'glm-4-flash', name: '文本主力链', maxFailover: 3, status: 1, remark: 'r', refCount: 2,
      targets: [{ channelId: 1, modelId: 11, priority: 100, weight: 100, degraded: 0, enabled: 1 }] },
    { id: 5, alias: 'exp-link-01', name: '实验链', maxFailover: 3, status: 0, remark: '', refCount: 0, targets: [] },
  ],
};
const channelsPage = {
  total: 2,
  records: [
    { id: 1, code: 'zhipu-01', name: '智谱', provider: 'zhipu', status: 1 },
    { id: 4, code: 'mock-01', name: 'Mock 渠道', provider: 'mock', status: 2 },
  ],
};
const modelsPage = {
  total: 1,
  records: [{ id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 }],
};

beforeEach(() => {
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_method: string, path: string, body?: { channelId?: number }) => {
    if (path === '/routes/page') return Promise.resolve(routesPage);
    if (path === '/channels/page') return Promise.resolve(channelsPage);
    if (path === '/models/page') {
      // 契约：channelId 必填（ModelsPageReq @NotNull），逐渠道拉取
      if (!body?.channelId) return Promise.reject(new Error('channelId 必填'));
      return Promise.resolve({ ...modelsPage, records: modelsPage.records.filter((m) => m.channelId === body.channelId) });
    }
    return Promise.reject(new Error(`unexpected path: ${path}`));
  });
});

describe('useRoutesData — 路由/渠道并发 + 逐渠道并发拉模型（contracts/admin-api.md 实测契约：channelId 必填）', () => {
  it('挂载后拉 routes/page + channels/page，再按渠道并发拉 models/page 并汇总', async () => {
    const { result } = renderHook(() => useRoutesData());
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.routes).toEqual(routesPage.records);
    expect(result.current.channels).toEqual(channelsPage.records);
    expect(result.current.models).toEqual(modelsPage.records); // 两渠道模型汇总
    const modelCalls = (api as Mock).mock.calls.filter((c) => c[1] === '/models/page');
    expect(modelCalls.map((c) => c[2]?.channelId).sort()).toEqual([1, 4]);
    // 批 1：取全量助手 fetchAllPages 契约（size 200 固定、短页终止、channelId 必填保持）
    expect(modelCalls[0][2]).toEqual({ page: 1, size: 200, channelId: expect.any(Number) });
  });

  it('reload 重新拉取（保存后刷新统计）', async () => {
    const { result } = renderHook(() => useRoutesData());
    await waitFor(() => expect(result.current.loading).toBe(false));
    const afterFirst = (api as Mock).mock.calls.length;
    await result.current.reload();
    expect((api as Mock).mock.calls.length).toBe(afterFirst * 2);
  });

  it('任一渠道模型拉取失败 → error 暴露给页面 toast，loading 复位且数据为空', async () => {
    // 注意：renderHook 挂载即触发加载，reject 必须先于挂载设置
    (api as Mock).mockReset();
    (api as Mock).mockRejectedValue(new Error('network down'));
    const { result } = renderHook(() => useRoutesData());
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.error).toBeInstanceOf(Error);
    expect(result.current.routes).toEqual([]);
    expect(result.current.channels).toEqual([]);
    expect(result.current.models).toEqual([]);
  });
});
