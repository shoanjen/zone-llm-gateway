import type { ChannelOption, ModelRow, RouteTargetDraft } from './types';

interface NodePanelProps {
  channel: ChannelOption;
  model: ModelRow;
  target: RouteTargetDraft;
  index: number;
  onWeight: (v: number) => void;
  onDegraded: () => void;
  onRemove: () => void;
}

/** 节点属性面板：weight / degraded / 删除候选（FR-009；weight 口径见 data-model.md §1 RouteTarget.weight） */
export default function NodePanel({ channel, model, target, onWeight, onDegraded, onRemove }: NodePanelProps) {
  return (
    <div className="node-panel">
      <span className="np-title">
        <i className="fa-solid fa-sliders" style={{ color: 'var(--brand)' }} />
        节点属性 · <span className="m">{channel.code} / {model.modelName}</span>
      </span>
      <span className="np-field">
        weight <span className="en">同优先级加权分流</span>
        <input
          aria-label="weight" className="num-input" type="number" min={1} style={{ width: 64 }}
          value={target.weight}
          onChange={(e) => onWeight(+e.target.value || 100)}
        />
      </span>
      <span className="np-field">
        degraded <span className="en">跨模型降级候选</span>
        <span
          aria-label="degraded"
          role="switch"
          aria-checked={!!target.degraded}
          className={`switch${target.degraded ? ' on' : ''}`}
          onClick={onDegraded}
        />
      </span>
      <button type="button" className="btn-ghost danger" style={{ padding: '4px 12px', fontSize: 11.5 }} onClick={onRemove}>
        <i className="fa-solid fa-trash" />&nbsp;删除候选
      </button>
      <span className="np-hint">weight 仅同优先级并行分流时生效（当前链为串行，字段保留）</span>
    </div>
  );
}
