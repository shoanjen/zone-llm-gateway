import type { ChannelOption, ModelRow, RouteTargetDraft } from './types';

export const CAP_CN: Record<string, string> = { chat: '对话', vision: '视觉', embedding: '向量' };

export const PROVIDER_COLORS: Record<string, string> = {
  zhipu: '#0891B2',
  deepseek: '#7C3AED',
  siliconflow: '#059669',
  openai_compat: '#4F46E5',
  mock: '#94A3B8',
};

interface CanvasNodeProps {
  target: RouteTargetDraft;
  index: number; // 位次 → priority 展示 (i+1)*100（data-model.md §1 RouteTarget.priority 派生）
  channel: ChannelOption;
  model: ModelRow;
  selected: boolean;
  onClick: () => void;
  onDragStart: (e: React.DragEvent, index: number) => void;
  onDragEnd: () => void;
  /** 供画布槽位/集成测试定位（data-testid） */
  testId?: string;
}

/** 画布节点卡：渠道/模型/能力/上下文/降级/派生位次（FR-004） */
export default function CanvasNode({ target, index, channel, model, selected, onClick, onDragStart, onDragEnd, testId }: CanvasNodeProps) {
  const deg = !!target.degraded;
  const color = PROVIDER_COLORS[channel.provider] ?? '#94A3B8';
  return (
    <div
      data-testid={testId}
      className={`node-card${deg ? ' degraded-n' : ''}${selected ? ' selected' : ''}`}
      draggable
      id={`node-${index}`}
      onClick={onClick}
      onDragStart={(e) => onDragStart(e, index)}
      onDragEnd={onDragEnd}
      title="点节点改属性；拖动换序"
    >
      <div className="nc-ch">
        <span className="ch-dot" style={{ background: color }} />
        {channel.name}
        <span style={{ fontSize: 9, color: 'var(--text-muted)', fontFamily: 'var(--mono)' }}>{channel.code}</span>
      </div>
      <div className="nc-model">{model.modelName}</div>
      <div className="nc-foot">
        <span className={`cap-pill ${model.capability}`}>{CAP_CN[model.capability] ?? model.capability}</span>
        {!!model.contextLength && <span style={{ fontSize: 9.5, color: 'var(--text-muted)', fontFamily: 'var(--mono)' }}>{Math.round(model.contextLength / 1000)}k</span>}
        {model.status === 0 && <span className="off-pill">停用</span>}
        {deg && <span className="deg-pill">DEGRADED</span>}
        <span style={{ fontSize: 9.5, color: 'var(--text-muted)', fontFamily: 'var(--mono)', marginLeft: 'auto' }}>p{(index + 1) * 100}</span>
      </div>
    </div>
  );
}
