import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import CanvasNode from './CanvasNode';
import type { ChannelOption, ModelRow, RouteTargetDraft } from './types';

const channel: ChannelOption = { id: 1, code: 'zhipu-01', name: '智谱', provider: 'zhipu', status: 1 };
const model: ModelRow = { id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 };
const target: RouteTargetDraft = { channelId: 1, modelId: 11, weight: 100, degraded: 0 };

const setup = (overrides?: { target?: Partial<RouteTargetDraft>; model?: Partial<ModelRow>; selected?: boolean }) => {
  const props = {
    target: { ...target, ...overrides?.target },
    index: 0,
    channel,
    model: { ...model, ...overrides?.model },
    selected: overrides?.selected ?? false,
    onClick: vi.fn(),
    onDragStart: vi.fn(),
    onDragEnd: vi.fn(),
  };
  render(<CanvasNode {...props} />);
  return props;
};

describe('CanvasNode — 节点卡片（FR-004）', () => {
  it('渲染渠道名/渠道码/模型名/能力徽章/上下文/派生位次 p100', () => {
    setup();
    expect(screen.getByText('智谱')).toBeInTheDocument();
    expect(screen.getByText('zhipu-01')).toBeInTheDocument();
    expect(screen.getByText('glm-4-flash')).toBeInTheDocument();
    expect(screen.getByText('对话')).toBeInTheDocument();
    expect(screen.getByText('128k')).toBeInTheDocument();
    expect(screen.getByText('p100')).toBeInTheDocument();
  });

  it('degraded → DEGRADED 徽章 + degraded-n 边框态', () => {
    setup({ target: { degraded: 1 } });
    expect(screen.getByText('DEGRADED')).toBeInTheDocument();
    expect(screen.getByText('glm-4-flash').closest('.node-card')?.className).toContain('degraded-n');
  });

  it('selected → 选中环样式', () => {
    setup({ selected: true });
    expect(screen.getByText('glm-4-flash').closest('.node-card')?.className).toContain('selected');
  });

  it('模型停用 → 「停用」标记（仍渲染，FR-012 透传）', () => {
    setup({ model: { status: 0 } });
    expect(screen.getByText('停用')).toBeInTheDocument();
  });

  it('contextLength 缺省 → 不显示 k 值', () => {
    setup({ model: { contextLength: 0 } });
    expect(screen.queryByText('128k')).not.toBeInTheDocument();
  });

  it('点节点 → onClick；拖起 → onDragStart(index)', () => {
    const props = setup();
    const card = screen.getByText('glm-4-flash').closest('.node-card') as HTMLElement;
    fireEvent.click(card);
    expect(props.onClick).toHaveBeenCalledTimes(1);
    fireEvent.dragStart(card);
    expect(props.onDragStart).toHaveBeenCalledWith(expect.anything(), 0);
  });
});
