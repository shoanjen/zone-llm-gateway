import { computeWireSegments, type WireBox } from './canvasLogic';

interface CanvasWiresProps {
  boxes: WireBox[];      // IN/OUT 端点与节点卡的布局盒（文档序，容器坐标系）
  width: number;
  height: number;
}

/** 连线层（FR-020 渲染）：几何计算在 canvasLogic.computeWireSegments（纯函数已测），此处仅渲染 */
export default function CanvasWires({ boxes, width, height }: CanvasWiresProps) {
  const segs = computeWireSegments(boxes, width);
  return (
    <svg className="wire-svg" width={width} height={height}>
      <defs>
        <marker id="wireArrow" markerWidth="7" markerHeight="7" refX="5" refY="3" orient="auto">
          <path d="M0,0 L6,3 L0,6 Z" fill="#94A3B8" />
        </marker>
      </defs>
      {segs.map((d, i) => (
        <path key={i} d={d} fill="none" stroke="#94A3B8" strokeWidth="1.5" strokeLinejoin="round" markerEnd="url(#wireArrow)" />
      ))}
    </svg>
  );
}
