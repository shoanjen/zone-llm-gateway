import { useState } from 'react';
import { CAP_CN, PROVIDER_COLORS } from './CanvasNode';
import { filterModels } from './canvasLogic';
import type { ChannelOption, ModelRow } from './types';

interface ModelLibraryProps {
  channels: ChannelOption[];
  models: ModelRow[];
  /** 当前编辑缓冲已收录的 `channelId:modelId` 键（FR-014 置灰判定源，data-model.md §2） */
  inChainKeys: Set<string>;
  onModelDragStart: (e: React.DragEvent, channelId: number, modelId: number) => void;
  onModelDragEnd: () => void;
}

const CAP_CHIPS = [['all', '全部'], ['chat', '对话'], ['vision', '视觉'], ['embedding', '向量']] as const;

/** 模型区：按渠道分组 + 搜索/能力筛选 + 源头约束（停用/待配置整组置灰、已入链置灰）（FR-011–FR-014） */
export default function ModelLibrary({ channels, models, inChainKeys, onModelDragStart, onModelDragEnd }: ModelLibraryProps) {
  const [kw, setKw] = useState('');
  const [cap, setCap] = useState<string>('all');
  const [collapsed, setCollapsed] = useState<Set<number>>(new Set());

  const filtered = filterModels(models, { kw, cap });
  const groups = channels
    .map((ch) => ({ ch, ms: filtered.filter((m) => m.channelId === ch.id) }))
    .filter((g) => g.ms.length > 0);

  const toggleGrp = (id: number) => {
    setCollapsed((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id); else next.add(id);
      return next;
    });
  };

  return (
    <section className="panel models-panel fade-up" aria-label="模型库">
      <div className="panel-head">
        <i className="fa-solid fa-cubes" style={{ color: 'var(--brand)', fontSize: 12 }} />
        <span className="t">模型库</span>
        <span className="cnt">{filtered.length}</span>
      </div>
      <div className="model-toolbar">
        <div className="search-box">
          <i className="fa-solid fa-magnifying-glass" />
          <input placeholder="搜索模型名" value={kw} onChange={(e) => setKw(e.target.value)} />
        </div>
        <div className="cap-chips">
          {CAP_CHIPS.map(([v, lb]) => (
            <span key={v} className={`cap-chip${cap === v ? ' on' : ''}`} onClick={() => setCap(v)}>{lb}</span>
          ))}
        </div>
      </div>
      <div className="model-list">
        {groups.map(({ ch, ms }) => {
          const color = PROVIDER_COLORS[ch.provider] ?? '#94A3B8';
          const disabled = ch.status !== 1; // data-model.md §1 Channel.status：≠1 整组置灰不可拖（FR-013）
          const isCollapsed = collapsed.has(ch.id);
          return (
            <div key={ch.id} className={`model-group${disabled ? ' disabled-ch' : ''}`}>
              <div className={`grp-head${isCollapsed ? ' collapsed' : ''}`} onClick={() => toggleGrp(ch.id)}>
                <i className="fa-solid fa-chevron-down chev" />
                <span className="ch-dot" style={{ background: color }} />
                <span className="nm">{ch.name}</span>
                <span className="cd">{ch.code}</span>
                <span className="grp-status" style={ch.status === 1
                  ? { color: 'var(--success)', borderColor: 'rgba(5,150,105,.35)', background: 'rgba(5,150,105,.06)' }
                  : { color: 'var(--warning)', borderColor: 'rgba(217,119,6,.4)', background: 'rgba(217,119,6,.07)' }}>
                  {ch.status === 1 ? '启用' : ch.status === 2 ? '待配置' : '停用'}
                </span>
                <span className="n">{ms.length}</span>
              </div>
              {!isCollapsed && ms.map((m) => {
                const inChain = inChainKeys.has(`${m.channelId}:${m.id}`); // data-model.md §1 RouteTarget 身份键
                const cantDrag = disabled || inChain;
                return (
                  <div
                    key={m.id}
                    className={`model-card${inChain ? ' in-chain' : ''}`}
                    draggable={!cantDrag}
                    onDragStart={cantDrag ? undefined : (e) => onModelDragStart(e, ch.id, m.id)}
                    onDragEnd={cantDrag ? undefined : onModelDragEnd}
                    title={inChain ? '已在当前链中，不可重复添加' : disabled ? '渠道不可用，候选不可添加' : '拖入画布添加为候选'}
                  >
                    <div className="mc-name">
                      <span title={m.modelName}>{m.modelName}</span>
                      {m.status === 0 && <span className="off-pill">停用</span>}
                    </div>
                    <div className="mc-foot">
                      <span className={`cap-pill ${m.capability}`}>{CAP_CN[m.capability] ?? m.capability}</span>
                      {inChain && <span className="inchain-pill">已入链</span>}
                      {!!m.contextLength && <span style={{ fontSize: 9.5, color: 'var(--text-muted)', fontFamily: 'var(--mono)' }}>{Math.round(m.contextLength / 1000)}k</span>}
                      <span className="mc-meta">¥{m.priceIn}/¥{m.priceOut} 每M</span>
                    </div>
                  </div>
                );
              })}
            </div>
          );
        })}
        {groups.length === 0 && (
          <div style={{ textAlign: 'center', padding: '30px 8px', fontSize: 12, color: 'var(--text-muted)' }}>
            没有匹配的模型<br /><span style={{ fontSize: 11 }}>调整搜索或能力筛选</span>
          </div>
        )}
      </div>
    </section>
  );
}
