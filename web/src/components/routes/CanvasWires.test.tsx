import { describe, it, expect } from 'vitest';
import { render } from '@testing-library/react';
import CanvasWires from './CanvasWires';
import { computeWireSegments, type WireBox } from './canvasLogic';

const boxes: WireBox[] = [
  { left: 0, top: 100, width: 172, height: 86 },
  { left: 202, top: 100, width: 172, height: 86 },
  { left: 0, top: 300, width: 172, height: 86 },
];

describe('CanvasWires — 连线层（FR-020 渲染）', () => {
  it('按 boxes 绘制 n-1 条 path，d 与几何引擎一致', () => {
    const { container } = render(<CanvasWires boxes={boxes} width={706} height={420} />);
    const svg = container.querySelector('svg.wire-svg') as SVGSVGElement;
    expect(svg).toBeInTheDocument();
    expect(svg.getAttribute('width')).toBe('706');
    expect(svg.getAttribute('height')).toBe('420');
    const paths = svg.querySelectorAll('path[marker-end]');
    expect(paths.length).toBe(2);
    const expected = computeWireSegments(boxes, 706);
    paths.forEach((p, i) => expect(p.getAttribute('d')).toBe(expected[i]));
  });

  it('空 boxes → 无 path', () => {
    const { container } = render(<CanvasWires boxes={[]} width={706} height={420} />);
    expect(container.querySelectorAll('path[marker-end]').length).toBe(0);
  });

  it('箭头 marker 定义存在（orient=auto）', () => {
    const { container } = render(<CanvasWires boxes={boxes} width={706} height={420} />);
    const marker = container.querySelector('marker#wireArrow');
    expect(marker).toBeInTheDocument();
    expect(marker?.getAttribute('orient')).toBe('auto');
  });
});
