import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, within } from '@testing-library/react';
import RouteList from './RouteList';
import type { RouteView } from './types';

const routes: RouteView[] = [
  { id: 1, alias: 'glm-4-flash', name: '文本主力链', maxFailover: 3, status: 1, remark: '', refCount: 2,
    targets: [
      { channelId: 1, modelId: 11, priority: 100, weight: 100, degraded: 0, enabled: 1 },
      { channelId: 3, modelId: 31, priority: 200, weight: 100, degraded: 1, enabled: 1 },
      { channelId: 2, modelId: 21, priority: 300, weight: 100, degraded: 1, enabled: 1 },
    ] },
  { id: 5, alias: 'exp-link-01', name: '实验链', maxFailover: 3, status: 0, remark: '', refCount: 0, targets: [] },
];

const setup = (overrides?: Partial<Parameters<typeof RouteList>[0]>) => {
  const props = {
    routes, selectedId: 1 as number | null | 'NEW',
    onSelect: vi.fn(), onToggle: vi.fn(), onDelete: vi.fn(), onCreate: vi.fn(),
    ...overrides,
  };
  render(<RouteList {...props} />);
  return props;
};

describe('RouteList — 路由区列表（FR-002/FR-003）', () => {
  it('逐条展示名称/别名/启停状态/候选数/降级数/被引用数', () => {
    setup();
    expect(screen.getByText('文本主力链')).toBeInTheDocument();
    expect(screen.getByText('glm-4-flash')).toBeInTheDocument();
    expect(screen.getByText('实验链')).toBeInTheDocument();
    expect(screen.getByText('3候选')).toBeInTheDocument();
    expect(screen.getByText(/2降级/)).toBeInTheDocument();
    expect(screen.getByText(/被 2 引用/)).toBeInTheDocument();
    expect(screen.getByText('0候选')).toBeInTheDocument();
  });

  it('搜索框输入关键字即时过滤（名称或别名，FR-002）', () => {
    setup();
    fireEvent.change(screen.getByPlaceholderText('搜索 名称 / 别名'), { target: { value: 'EXP' } });
    expect(screen.getByText('实验链')).toBeInTheDocument();
    expect(screen.queryByText('文本主力链')).not.toBeInTheDocument();
  });

  it('无命中 → 空态文案', () => {
    setup();
    fireEvent.change(screen.getByPlaceholderText('搜索 名称 / 别名'), { target: { value: 'zzz' } });
    expect(screen.getByText('无匹配路由')).toBeInTheDocument();
  });

  it('点选条目 → onSelect(id)', () => {
    const props = setup();
    fireEvent.click(screen.getByText('实验链'));
    expect(props.onSelect).toHaveBeenCalledWith(5);
  });

  it('选中条目带 active 高亮', () => {
    setup({ selectedId: 1 });
    expect(screen.getByText('文本主力链').closest('.route-item')?.className).toContain('active');
  });

  it('行内启停按钮 → onToggle(route)，且不触发 onSelect（stopPropagation）', () => {
    const props = setup({ selectedId: 1 });
    fireEvent.click(screen.getByLabelText('停用'));
    expect(props.onToggle).toHaveBeenCalledWith(routes[0]);
    expect(props.onSelect).not.toHaveBeenCalled();
  });

  it('停用路由的启停按钮 label 为「启用」', () => {
    setup({ selectedId: 5 });
    expect(screen.getByLabelText('启用')).toBeInTheDocument();
  });

  it('删除按钮 → onDelete(route)，不触发 onSelect', () => {
    const props = setup({ selectedId: 1 });
    const item = screen.getByText('文本主力链').closest('.route-item') as HTMLElement;
    fireEvent.click(within(item).getByLabelText('删除路由'));
    expect(props.onDelete).toHaveBeenCalledWith(routes[0]);
    expect(props.onSelect).not.toHaveBeenCalled();
  });

  it('头部「新建」按钮 → onCreate', () => {
    const props = setup();
    fireEvent.click(screen.getByLabelText('新建路由'));
    expect(props.onCreate).toHaveBeenCalled();
  });
});
