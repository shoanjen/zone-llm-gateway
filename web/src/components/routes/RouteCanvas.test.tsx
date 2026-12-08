import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { App as AntdApp } from 'antd';
import RouteCanvas from './RouteCanvas';
import { toDraft, newDraft } from './canvasLogic';
import type { ChannelOption, ModelRow, RouteView, DraftState, PageState } from './types';

const channels: ChannelOption[] = [
  { id: 1, code: 'zhipu-01', name: '智谱', provider: 'zhipu', status: 1 },
  { id: 3, code: 'siliconflow-01', name: '硅基流动', provider: 'siliconflow', status: 1 },
];
const models: ModelRow[] = [
  { id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 },
  { id: 31, channelId: 3, modelName: 'Qwen/Qwen2.5-7B', capability: 'chat', contextLength: 32000, priceIn: 0, priceOut: 0, status: 1 },
];
const route: RouteView = {
  id: 1, alias: 'glm-4-flash', name: '文本主力链', maxFailover: 3, status: 1, remark: '主力', refCount: 2,
  targets: [
    { channelId: 1, modelId: 11, priority: 100, weight: 100, degraded: 0, enabled: 1 },
    { channelId: 3, modelId: 31, priority: 200, weight: 100, degraded: 1, enabled: 1 },
  ],
};

const setup = (over: {
  state?: PageState; route?: RouteView | null; draft?: DraftState | null; dirty?: boolean;
  selectedNode?: number;
}) => {
  const merged = {
    state: (over.state ?? 'EDITING') as PageState,
    route: over.route !== undefined ? over.route : route,
    draft: over.draft !== undefined ? over.draft : toDraft(over.route ?? route),
    dirty: over.dirty ?? false,
    channels, models,
    selectedNode: over.selectedNode ?? -1,
    dragType: null as 'model' | 'move' | null,
    onDraftChange: vi.fn(),
    onAliasInput: vi.fn(),
    onSave: vi.fn(),
    onCancelCreate: vi.fn(),
    onPickNode: vi.fn(),
    onNodeDragStart: vi.fn(),
    onDragEnd: vi.fn(),
    onModelDrop: vi.fn(),
    onMoveDrop: vi.fn(),
    onToast: vi.fn(),
    onRemoveNode: vi.fn(),
  };
  render(<AntdApp><RouteCanvas {...merged} /></AntdApp>);
  return merged;
};

const dataTransfer = (payload: string) => ({ dataTransfer: { getData: () => payload, setData: vi.fn() } });

describe('RouteCanvas — EDITING 画布（FR-004/FR-005/FR-006）', () => {
  it('头部：名称回填/alias 只读药丸/启停徽标/引用徽标；属性行回填；节点与槽位渲染', () => {
    setup({});
    expect(screen.getByDisplayValue('文本主力链')).toBeInTheDocument();
    expect(screen.getByText('glm-4-flash', { selector: '.alias-pill' })).toBeInTheDocument();
    expect(screen.getByText('启用')).toBeInTheDocument();
    expect(screen.getByText('被 2 个应用/密钥引用')).toBeInTheDocument();
    expect(screen.getByLabelText('max_failover')).toHaveValue(3);
    expect(screen.getByLabelText('remark')).toHaveValue('主力');
    expect(screen.getAllByTestId('canvas-node')).toHaveLength(2);
    expect(screen.getByText('IN')).toBeInTheDocument();
    expect(screen.getByText('OUT')).toBeInTheDocument();
    expect(screen.getAllByTestId('canvas-gap')).toHaveLength(3); // n+1 槽位
  });

  it('名称编辑 → onDraftChange(name)；点保存 → onSave', () => {
    const p = setup({});
    fireEvent.change(screen.getByDisplayValue('文本主力链'), { target: { value: '新名' } });
    expect((p.onDraftChange.mock.lastCall?.[0] as DraftState).name).toBe('新名');
    fireEvent.click(screen.getByLabelText('保存路由链'));
    expect(p.onSave).toHaveBeenCalledTimes(1);
  });

  it('点节点 → onPickNode(i)；selectedNode 命中时渲染属性面板', () => {
    const p = setup({ selectedNode: 1 });
    fireEvent.click(screen.getAllByTestId('canvas-node')[0]);
    expect(p.onPickNode).toHaveBeenCalledWith(0);
    expect(screen.getByText('siliconflow-01 / Qwen/Qwen2.5-7B')).toBeInTheDocument();
    expect(screen.getByText('DEGRADED')).toBeInTheDocument();
  });

  it('缩放控件：+ 一次 → 110%，− → 回 100%（FR-018）', () => {
    setup({});
    fireEvent.click(screen.getByLabelText('放大画布'));
    expect(screen.getByText('110%')).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText('缩小画布'));
    expect(screen.getByText('100%')).toBeInTheDocument();
  });

  it('槽位 drop 模型负载 → onModelDrop(cid, mid, gap)；重复负载 → 阻断 + 提示（FR-014 兜底）', () => {
    const p = setup({});
    const gaps = screen.getAllByTestId('canvas-gap');
    fireEvent.drop(gaps[1], dataTransfer('model:2:21'));
    expect(p.onModelDrop).toHaveBeenCalledWith(2, 21, 1);
    fireEvent.drop(gaps[0], dataTransfer('model:1:11')); // 已在链上
    expect(p.onModelDrop).toHaveBeenCalledTimes(1);
    expect(p.onToast).toHaveBeenCalledWith('warning', '该渠道 × 模型已在链中');
  });

  it('槽位 drop move 负载 → onMoveDrop(from, gap)', () => {
    const p = setup({});
    fireEvent.dragStart(screen.getAllByTestId('canvas-node')[0], { dataTransfer: { setData: vi.fn() } });
    fireEvent.drop(screen.getAllByTestId('canvas-gap')[2], dataTransfer('move:0'));
    expect(p.onNodeDragStart).toHaveBeenCalledWith(0);
    expect(p.onMoveDrop).toHaveBeenCalledWith(0, 2);
  });

  it('dirty → 未保存徽标可见（FR-016 前置信号）', () => {
    setup({ dirty: true });
    expect(screen.getByText('未保存')).toBeInTheDocument();
  });
});

describe('RouteCanvas — DRAFTING 草稿态（FR-010）', () => {
  it('内联表单回填 + 创建/取消按钮；alias 输入 → onAliasInput', () => {
    const d = newDraft();
    d.alias = 'smoke-01';
    const p = setup({ state: 'DRAFTING', route: null, draft: d });
    expect(screen.getByText('新建路由链')).toBeInTheDocument();
    expect(screen.getByLabelText('对外模型别名')).toHaveValue('smoke-01');
    expect(screen.getByLabelText('路由名称')).toBeInTheDocument();
    expect(screen.getByLabelText('单请求最大切换')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('对外模型别名'), { target: { value: 'abc' } });
    expect(p.onAliasInput).toHaveBeenCalledWith('abc');
    fireEvent.click(screen.getByLabelText('创建并保存'));
    expect(p.onSave).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByLabelText('取消新建'));
    expect(p.onCancelCreate).toHaveBeenCalledTimes(1);
  });

  it('空链 → 拖放区 + model_not_found 提示；drop 负载 → onModelDrop(null 追加)', () => {
    const p = setup({ state: 'DRAFTING', route: null, draft: newDraft() });
    expect(screen.getByText(/保存前该别名的调用将返回 model_not_found/)).toBeInTheDocument();
    fireEvent.drop(screen.getByTestId('canvas-dropzone'), dataTransfer('model:1:11'));
    expect(p.onModelDrop).toHaveBeenCalledWith(1, 11, null);
  });
});

describe('RouteCanvas — NO_SELECT 空态', () => {
  it('展示引导文案', () => {
    setup({ state: 'NO_SELECT', route: null, draft: null });
    expect(screen.getByText('从左侧选择一条路由链，或点击「新建」开始组链')).toBeInTheDocument();
  });
});

describe('RouteCanvas — 评审修复（FR-018 滚轮缩放 / FR-009 删除清选中）', () => {
  it('Ctrl+滚轮放大 → 110%（FR-018 快捷缩放）', () => {
    setup({});
    const zone = document.querySelector('.pipeline-zone') as HTMLElement;
    fireEvent.wheel(zone, { ctrlKey: true, deltaY: -100 });
    expect(screen.getByText('110%')).toBeInTheDocument();
  });

  it('非 Ctrl 滚轮不缩放', () => {
    setup({});
    const zone = document.querySelector('.pipeline-zone') as HTMLElement;
    fireEvent.wheel(zone, { deltaY: -100 });
    expect(screen.getByText('100%')).toBeInTheDocument();
  });

  it('删除候选 → onRemoveNode(i)（容器清选中，防面板跳位）', () => {
    const p = setup({ selectedNode: 0 });
    fireEvent.click(screen.getByText('删除候选'));
    expect(p.onRemoveNode).toHaveBeenCalledWith(0);
  });
});
