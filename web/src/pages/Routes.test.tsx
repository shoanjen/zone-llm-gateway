import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { App as AntdApp } from 'antd';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn() }));
import api from '../api/client';
import RoutesPage from './Routes';

const routesPage = {
  total: 2,
  records: [
    { id: 1, alias: 'glm-4-flash', name: '文本主力链', maxFailover: 3, status: 1, remark: '主力', refCount: 2,
      targets: [
        { channelId: 1, modelId: 11, priority: 100, weight: 100, degraded: 0, enabled: 1 },
        { channelId: 3, modelId: 31, priority: 200, weight: 100, degraded: 1, enabled: 1 },
      ] },
    { id: 5, alias: 'exp-link-01', name: '实验链', maxFailover: 3, status: 0, remark: '', refCount: 0, targets: [] },
  ],
};
const channelsPage = {
  total: 2,
  records: [
    { id: 1, code: 'zhipu-01', name: '智谱', provider: 'zhipu', status: 1 },
    { id: 3, code: 'siliconflow-01', name: '硅基流动', provider: 'siliconflow', status: 1 },
  ],
};
const modelsPage = {
  total: 2,
  records: [
    { id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 },
    { id: 12, channelId: 1, modelName: 'glm-4.7', capability: 'chat', contextLength: 200000, priceIn: 2, priceOut: 8, status: 1 },
    { id: 31, channelId: 3, modelName: 'Qwen/Qwen2.5-7B', capability: 'chat', contextLength: 32000, priceIn: 0, priceOut: 0, status: 1 },
  ],
};

const createdRoutes: { id: number; alias: string; name: string; maxFailover: number; status: number; remark: string; refCount: number; targets: never[] }[] = [];
let nextId = 999;

beforeEach(() => {
  createdRoutes.length = 0;
  nextId = 999;
  (api as Mock).mockReset();
  (api as Mock).mockImplementation((_m: string, path: string, body?: { channelId?: number; alias?: string; name?: string; maxFailover?: number; remark?: string }) => {
    if (path === '/routes/page') return Promise.resolve({ ...routesPage, records: [...routesPage.records, ...createdRoutes] });
    if (path === '/channels/page') return Promise.resolve(channelsPage);
    if (path === '/models/page') {
      const cid = body?.channelId as number | undefined;
      if (!cid) return Promise.reject(new Error('channelId 必填'));
      return Promise.resolve({ ...modelsPage, records: modelsPage.records.filter((m) => m.channelId === cid) });
    }
    if (path === '/routes/create') {
      const res = { id: nextId++, alias: body?.alias ?? '', name: body?.name ?? '', maxFailover: body?.maxFailover ?? 3, status: 1, remark: body?.remark ?? '', refCount: 0, targets: [] };
      createdRoutes.push(res);
      return Promise.resolve(res);
    }
    return Promise.resolve({});
  });
});

const renderPage = () => render(<AntdApp><RoutesPage /></AntdApp>);
const dataTransfer = (payload: string) => ({ dataTransfer: { getData: () => payload, setData: vi.fn() } });

async function loadAndSelect() {
  renderPage();
  await waitFor(() => expect(screen.getByText('文本主力链')).toBeInTheDocument());
  fireEvent.click(screen.getByText('文本主力链'));
  await waitFor(() => expect(screen.getByText('glm-4-flash', { selector: '.alias-pill' })).toBeInTheDocument());
}

describe('Routes 容器 — 三区装配与状态机（US1/T004）', () => {
  it('加载后三区渲染；点选路由 → 画布载入该链', async () => {
    await loadAndSelect();
    expect(screen.getByText('文本主力链')).toBeInTheDocument();      // 路由区
    expect(screen.getByText('模型库')).toBeInTheDocument();          // 模型区
    expect(screen.getAllByTestId('canvas-node')).toHaveLength(2);    // 画布链
  });

  it('模型区已入链置灰联动：选中文本主力链后 glm-4-flash 置灰标「已入链」', async () => {
    await loadAndSelect();
    const card = screen.getByText('glm-4-flash', { selector: '.mc-name span' }).closest('.model-card') as HTMLElement;
    expect(card.className).toContain('in-chain');
    expect(within(card).getByText('已入链')).toBeInTheDocument();
  });
});

describe('Routes 容器 — 保存闭环（US2/T015）', () => {
  it('改名 + 保存 → 依序调 /routes/update 与 /routes/targets，priority 按位置重排', async () => {
    await loadAndSelect();
    fireEvent.change(screen.getByDisplayValue('文本主力链'), { target: { value: '改名链' } });
    fireEvent.click(screen.getByLabelText('保存路由链'));
    await waitFor(() => expect(api).toHaveBeenCalledWith('POST', '/routes/update', expect.objectContaining({ id: 1, name: '改名链' })));
    const targetsCall = (api as Mock).mock.calls.find((c) => c[1] === '/routes/targets');
    expect(targetsCall?.[2]).toEqual({
      routeId: 1,
      targets: [
        expect.objectContaining({ channelId: 1, modelId: 11, priority: 100 }),
        expect.objectContaining({ channelId: 3, modelId: 31, priority: 200 }),
      ],
    });
    await waitFor(() => expect(screen.queryByText('未保存')).not.toBeInTheDocument());
  });

  it('拖模型卡入槽位 → targets 追加并随保存提交', async () => {
    await loadAndSelect();
    const gaps = screen.getAllByTestId('canvas-gap');
    fireEvent.drop(gaps[gaps.length - 1], dataTransfer('model:1:12'));
    await waitFor(() => expect(screen.getAllByTestId('canvas-node')).toHaveLength(3));
    fireEvent.click(screen.getByLabelText('保存路由链'));
    await waitFor(() => {
      const t = (api as Mock).mock.calls.find((c) => c[1] === '/routes/targets');
      expect((t?.[2] as { targets: { modelId: number }[] }).targets.map((x) => x.modelId)).toEqual([11, 31, 12]);
    });
  });

  it('重复模型 drop → 阻断提示且 targets 不变', async () => {
    await loadAndSelect();
    fireEvent.drop(screen.getAllByTestId('canvas-gap')[0], dataTransfer('model:1:11'));
    expect(await screen.findByText('该渠道 × 模型已在链中')).toBeInTheDocument();
    expect(screen.getAllByTestId('canvas-node')).toHaveLength(2);
  });
});

describe('Routes 容器 — dirty 守卫（US6/T025）', () => {
  it('有未保存更改切换路由 → 确认弹层；放弃后切到目标且 dirty 清零', async () => {
    await loadAndSelect();
    fireEvent.change(screen.getByDisplayValue('文本主力链'), { target: { value: 'x' } });
    expect(screen.getByText('未保存')).toBeInTheDocument();
    fireEvent.click(screen.getByText('实验链'));
    expect(await screen.findByText('有未保存的更改', { selector: '.ant-modal-confirm-title' })).toBeInTheDocument();
    fireEvent.click(screen.getByText('放弃更改并切换'));
    await waitFor(() => expect(screen.getByText('exp-link-01', { selector: '.alias-pill' })).toBeInTheDocument());
    expect(screen.queryByText('未保存')).not.toBeInTheDocument();
  });

  it('确认层点「继续编辑」→ 停留原路由', async () => {
    await loadAndSelect();
    fireEvent.change(screen.getByDisplayValue('文本主力链'), { target: { value: 'x' } });
    fireEvent.click(screen.getByText('实验链'));
    await screen.findByText('有未保存的更改', { selector: '.ant-modal-confirm-title' });
    fireEvent.click(screen.getByText('继续编辑'));
    await waitFor(() => expect(screen.getByText('glm-4-flash', { selector: '.alias-pill' })).toBeInTheDocument());
  });
});

describe('Routes 容器 — 草稿态创建（US3/T017）', () => {
  it('空 alias 创建 → 报错且不调 /routes/create', async () => {
    renderPage();
    await waitFor(() => expect(screen.getByText('文本主力链')).toBeInTheDocument());
    fireEvent.click(screen.getByLabelText('新建路由'));
    fireEvent.click(screen.getByLabelText('创建并保存'));
    expect(await screen.findByText('请填写对外模型别名（alias）')).toBeInTheDocument();
    expect((api as Mock).mock.calls.some((c) => c[1] === '/routes/create')).toBe(false);
  });

  it('已存在别名 → 唯一性报错不落库', async () => {
    renderPage();
    await waitFor(() => expect(screen.getByText('文本主力链')).toBeInTheDocument());
    fireEvent.click(screen.getByLabelText('新建路由'));
    fireEvent.change(screen.getByLabelText('对外模型别名'), { target: { value: 'glm-4-flash' } });
    fireEvent.click(screen.getByLabelText('创建并保存'));
    expect(await screen.findByText(/已存在（alias 唯一）/)).toBeInTheDocument();
    expect((api as Mock).mock.calls.some((c) => c[1] === '/routes/create')).toBe(false);
  });

  it('填唯一别名 + 拖卡组链 → 保存依序调 create（返回新 id）与 targets（routeId=新 id）', async () => {
    renderPage();
    await waitFor(() => expect(screen.getByText('文本主力链')).toBeInTheDocument());
    fireEvent.click(screen.getByLabelText('新建路由'));
    fireEvent.change(screen.getByLabelText('对外模型别名'), { target: { value: 'new-01' } });
    fireEvent.drop(screen.getByTestId('canvas-dropzone'), dataTransfer('model:1:12'));
    await waitFor(() => expect(screen.getAllByTestId('canvas-node')).toHaveLength(1));
    fireEvent.click(screen.getByLabelText('创建并保存'));
    await waitFor(() => {
      const t = (api as Mock).mock.calls.find((c) => c[1] === '/routes/targets');
      expect(t?.[2]).toEqual({ routeId: 999, targets: [expect.objectContaining({ channelId: 1, modelId: 12, priority: 100 })] });
    });
    // 创建后画布切换为正式态且路由区刷新出新建路由
    expect(await screen.findByText('new-01', { selector: '.alias-pill' })).toBeInTheDocument();
  });
});
