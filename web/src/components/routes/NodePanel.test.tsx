import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import NodePanel from './NodePanel';
import type { ChannelOption, ModelRow, RouteTargetDraft } from './types';

const channel: ChannelOption = { id: 2, code: 'deepseek-01', name: 'DeepSeek', provider: 'deepseek', status: 1 };
const model: ModelRow = { id: 21, channelId: 2, modelName: 'deepseek-chat', capability: 'chat', contextLength: 64000, priceIn: 2, priceOut: 8, status: 1 };
const target: RouteTargetDraft = { channelId: 2, modelId: 21, weight: 100, degraded: 1 };

const setup = () => {
  const props = {
    channel, model, target, index: 1,
    onWeight: vi.fn(), onDegraded: vi.fn(), onRemove: vi.fn(),
  };
  render(<NodePanel {...props} />);
  return props;
};

describe('NodePanel — 节点属性面板（FR-009）', () => {
  it('标题含渠道码/模型名；weight 输入框回填当前值；degraded 开关呈 on 态', () => {
    setup();
    expect(screen.getByText('deepseek-01 / deepseek-chat')).toBeInTheDocument();
    expect(screen.getByLabelText('weight')).toHaveValue(100);
    expect(screen.getByLabelText('degraded').className).toContain('on');
    expect(screen.getByText(/仅同优先级并行分流时生效/)).toBeInTheDocument();
  });

  it('改 weight → onWeight(数值)', () => {
    const props = setup();
    fireEvent.change(screen.getByLabelText('weight'), { target: { value: '80' } });
    expect(props.onWeight).toHaveBeenCalledWith(80);
  });

  it('点 degraded 开关 → onDegraded；点「删除候选」→ onRemove', () => {
    const props = setup();
    fireEvent.click(screen.getByLabelText('degraded'));
    expect(props.onDegraded).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByText('删除候选'));
    expect(props.onRemove).toHaveBeenCalledTimes(1);
  });
});
