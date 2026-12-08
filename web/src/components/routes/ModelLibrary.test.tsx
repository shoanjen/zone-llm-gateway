import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, within } from '@testing-library/react';
import ModelLibrary from './ModelLibrary';
import type { ChannelOption, ModelRow } from './types';

const channels: ChannelOption[] = [
  { id: 1, code: 'zhipu-01', name: '智谱', provider: 'zhipu', status: 1 },
  { id: 4, code: 'mock-01', name: 'Mock 渠道', provider: 'mock', status: 2 },
];
const models: ModelRow[] = [
  { id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 },
  { id: 13, channelId: 1, modelName: 'glm-4.1v', capability: 'vision', contextLength: 128000, priceIn: 0, priceOut: 0, status: 0 },
  { id: 41, channelId: 4, modelName: 'mock-gpt-4o', capability: 'chat', contextLength: 8000, priceIn: 0, priceOut: 0, status: 1 },
];

const setup = (inChainKeys = new Set<string>()) => {
  const props = {
    channels, models, inChainKeys,
    onModelDragStart: vi.fn(),
    onModelDragEnd: vi.fn(),
  };
  render(<ModelLibrary {...props} />);
  return props;
};

const cardOf = (name: string) => screen.getByText(name).closest('.model-card') as HTMLElement;

describe('ModelLibrary — 模型区（FR-011/FR-012/FR-013/FR-014）', () => {
  it('按渠道分组：组头（名称/码/状态徽标/计数）+ 卡片字段（模型名/能力/上下文/单价）', () => {
    setup();
    expect(screen.getByText('智谱')).toBeInTheDocument();
    expect(screen.getByText('zhipu-01')).toBeInTheDocument();
    expect(screen.getByText('启用')).toBeInTheDocument();
    expect(screen.getByText('待配置')).toBeInTheDocument();
    const card = within(cardOf('glm-4-flash'));
    expect(card.getByText('glm-4-flash')).toBeInTheDocument();
    expect(card.getByText('对话')).toBeInTheDocument();
    expect(card.getByText('128k')).toBeInTheDocument();
    expect(card.getByText('¥0/¥0 每M')).toBeInTheDocument();
  });

  it('停用渠道整组置灰（disabled-ch）且卡片不可拖', () => {
    setup();
    const grp = screen.getByText('Mock 渠道').closest('.model-group') as HTMLElement;
    expect(grp.className).toContain('disabled-ch');
    expect(cardOf('mock-gpt-4o').getAttribute('draggable')).not.toBe('true');
  });

  it('已入链卡片：in-chain 类 + 已入链标 + 不可拖', () => {
    setup(new Set(['1:11']));
    expect(cardOf('glm-4-flash').className).toContain('in-chain');
    expect(screen.getByText('已入链')).toBeInTheDocument();
    expect(cardOf('glm-4-flash').getAttribute('draggable')).not.toBe('true');
  });

  it('模型自身停用：标「停用」但仍可拖（FR-012 对齐现行）', () => {
    setup();
    expect(cardOf('glm-4.1v').getAttribute('draggable')).toBe('true');
    expect(cardOf('glm-4.1v').textContent).toContain('停用');
  });

  it('可拖卡片拖起 → onModelDragStart(e, channelId, modelId)', () => {
    const props = setup();
    fireEvent.dragStart(cardOf('glm-4-flash'));
    expect(props.onModelDragStart).toHaveBeenCalledWith(expect.anything(), 1, 11);
  });

  it('模型名搜索即时过滤；空态文案', () => {
    setup();
    fireEvent.change(screen.getByPlaceholderText('搜索模型名'), { target: { value: 'glm' } });
    expect(screen.getByText('glm-4-flash')).toBeInTheDocument();
    expect(screen.queryByText('mock-gpt-4o')).not.toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText('搜索模型名'), { target: { value: 'zzz' } });
    expect(screen.getByText(/没有匹配的模型/)).toBeInTheDocument();
  });

  it('能力筛选 chips：视觉 → 仅 vision 卡，选中态 on', () => {
    setup();
    const chips = screen.getByText('全部').closest('.cap-chips') as HTMLElement;
    fireEvent.click(within(chips).getByText('视觉'));
    expect(cardOf('glm-4.1v')).toBeInTheDocument();
    expect(screen.queryByText('glm-4-flash')).not.toBeInTheDocument();
    expect(within(chips).getByText('视觉').className).toContain('on');
    fireEvent.click(within(chips).getByText('全部'));
    expect(screen.getByText('glm-4-flash')).toBeInTheDocument();
  });

  it('分组折叠：点组头收起卡片、再点展开', () => {
    setup();
    fireEvent.click(screen.getByText('智谱'));
    expect(screen.queryByText('glm-4-flash')).not.toBeInTheDocument();
    fireEvent.click(screen.getByText('智谱'));
    expect(screen.getByText('glm-4-flash')).toBeInTheDocument();
  });
});
