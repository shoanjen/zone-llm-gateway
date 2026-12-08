import { Fragment, useLayoutEffect, useRef, useState } from 'react';
import CanvasNode from './CanvasNode';
import CanvasWires from './CanvasWires';
import NodePanel from './NodePanel';
import { clampZoom, edgePanDelta, isDuplicateTarget, type WireBox } from './canvasLogic';
import type { ChannelOption, DraftState, ModelRow, PageState, RouteView } from './types';

interface RouteCanvasProps {
  state: PageState;
  route: RouteView | null;
  draft: DraftState | null;
  dirty: boolean;
  channels: ChannelOption[];
  models: ModelRow[];
  selectedNode: number;
  /** 拖拽生命周期信号（容器维护）：gap 高亮与背景 drop 判定用 */
  dragType: 'model' | 'move' | null;
  onDraftChange: (next: DraftState) => void;
  onAliasInput: (v: string) => void;
  onSave: () => void;
  onCancelCreate: () => void;
  onPickNode: (i: number) => void;
  onNodeDragStart: (i: number) => void;
  onDragEnd: () => void;
  onModelDrop: (channelId: number, modelId: number, gap: number | null) => void;
  onMoveDrop: (from: number, gap: number) => void;
  onToast: (type: 'warning' | 'error', msg: string) => void;
  /** 删除候选（容器同步清选中，防位次复用致面板跳位，FR-009） */
  onRemoveNode: (i: number) => void;
}

/** 画布：头部/属性行/流水线（蛇形换行 + 沟槽连线 + 槽位拖放）/缩放/节点面板（FR-004–FR-006, FR-010, FR-018–FR-021） */
export default function RouteCanvas(p: RouteCanvasProps) {
  const [zoom, setZoom] = useState(1);
  const [boxes, setBoxes] = useState<WireBox[]>([]);
  const [hotGap, setHotGap] = useState<number | 'APPEND' | null>(null);
  const zoneRef = useRef<HTMLDivElement>(null);
  const wrapRef = useRef<HTMLDivElement>(null);
  const pipelineRef = useRef<HTMLDivElement>(null);

  // 连线测量：布局几何（offset 系）相对 zoom-wrap；缩放为整体变换不影响坐标（research.md D9）
  const measure = () => {
    const pipeline = pipelineRef.current;
    if (!pipeline || !wrapRef.current) { setBoxes((prev) => (prev.length ? [] : prev)); return; }
    const els = pipeline.querySelectorAll<HTMLElement>('.endpoint, .node-card');
    const next = [...els].map((el) => ({ left: el.offsetLeft, top: el.offsetTop, width: el.offsetWidth, height: el.offsetHeight }));
    setBoxes((prev) => {
      if (prev.length === next.length && prev.every((b, i) => b.left === next[i].left && b.top === next[i].top && b.width === next[i].width && b.height === next[i].height)) {
        return prev; // 等值守卫：几何未变不触发重渲染（useLayoutEffect 每次渲染后测量）
      }
      return next;
    });
  };
  useLayoutEffect(() => { measure(); }); // 每次渲染后测量（targets/selectedNode/结构变化即刷新）
  useLayoutEffect(() => {
    window.addEventListener('resize', measure);
    return () => window.removeEventListener('resize', measure);
  }, []);

  if (p.state === 'NO_SELECT') {
    return (
      <section className="panel canvas-panel" aria-label="画布">
        <div className="empty-canvas">
          <div className="empty-inner">
            <div className="big"><i className="fa-solid fa-diagram-project" /></div>
            <div className="t1">从左侧选择一条路由链，或点击「新建」开始组链</div>
            <div className="t2">画布支持从右侧模型库拖入卡片组成容灾链</div>
          </div>
        </div>
      </section>
    );
  }

  const isDrafting = p.state === 'DRAFTING';
  const targets = p.draft?.targets ?? [];
  const deg = targets.filter((t) => t.degraded).length;
  const refCount = p.route?.refCount ?? 0;
  const chById = (id: number) => p.channels.find((c) => c.id === id);
  const mdById = (id: number) => p.models.find((m) => m.id === id);

  const zoomCtrl = (
    <div className="zoom-ctrl" title="画布缩放（50%–150%，Ctrl+滚轮）">
      <button type="button" className="zc-btn" aria-label="缩小画布" onClick={() => setZoom((z) => clampZoom(z, -0.1))}><i className="fa-solid fa-minus" /></button>
      <span className="zc-val" style={{ fontFamily: 'var(--mono)' }}>{Math.round(zoom * 100)}%</span>
      <button type="button" className="zc-btn" aria-label="放大画布" onClick={() => setZoom((z) => clampZoom(z, 0.1))}><i className="fa-solid fa-plus" /></button>
      <button type="button" className="zc-btn" aria-label="重置缩放" onClick={() => setZoom(1)}><i className="fa-solid fa-rotate-left" /></button>
    </div>
  );

  const zonePan = (e: React.DragEvent) => {
    if (!p.dragType) return;
    e.preventDefault();
    const zone = zoneRef.current;
    if (!zone) return;
    const { dx, dy } = edgePanDelta(zone.getBoundingClientRect(), e.clientX, e.clientY);
    if (dx) zone.scrollLeft += dx;
    if (dy) zone.scrollTop += dy;
  };

  const dropTo = (gap: number | null, e: React.DragEvent) => {
    const payload = e.dataTransfer.getData('text/plain');
    if (payload.startsWith('model:')) {
      const [, cid, mid] = payload.split(':');
      const channelId = Number(cid), modelId = Number(mid);
      if (isDuplicateTarget(targets, channelId, modelId)) { p.onToast('warning', '该渠道 × 模型已在链中'); return; }
      p.onModelDrop(channelId, modelId, gap);
    } else if (payload.startsWith('move:')) {
      if (gap !== null) p.onMoveDrop(Number(payload.slice(5)), gap);
    }
  };

  const gapEl = (idx: number) => (
    <div
      key={`g${idx}`}
      data-testid="canvas-gap" data-idx={idx}
      className={`gap${hotGap === idx ? ' hot' : ''}`}
      onDragOver={(e) => { if (!p.dragType) return; e.preventDefault(); e.stopPropagation(); setHotGap(idx); }}
      onDragLeave={() => setHotGap((h) => (h === idx ? null : h))}
      onDrop={(e) => { e.preventDefault(); e.stopPropagation(); setHotGap(null); dropTo(idx, e); }}
    >
      <span className="insert-bar" />
    </div>
  );

  const nodeEl = (t: (typeof targets)[number], i: number) => {
    const ch = chById(t.channelId);
    const md = mdById(t.modelId);
    if (!ch || !md) return null;
    return (
      <CanvasNode
        key={`n${i}`} target={t} index={i} channel={ch} model={md} testId="canvas-node"
        selected={p.selectedNode === i}
        onClick={() => p.onPickNode(i)}
        onDragStart={(e, i2) => { e.dataTransfer.setData('text/plain', `move:${i2}`); p.onNodeDragStart(i2); }}
        onDragEnd={() => { setHotGap(null); p.onDragEnd(); }}
      />
    );
  };

  const chainArea = targets.length === 0 ? (
    <div className="pipeline-zone" ref={zoneRef} onDragOver={zonePan}
      onWheel={(e) => {
        if (!(e.ctrlKey || e.metaKey)) return;
        e.preventDefault();
        setZoom((z) => clampZoom(z, e.deltaY < 0 ? 0.1 : -0.1));
      }}>
      <div className="zoom-wrap" ref={wrapRef} style={{ transform: `scale(${zoom})`, transformOrigin: zoom > 1 ? 'top left' : 'top center' }}>
        <div
          className={`dropzone${hotGap === 'APPEND' ? ' hot' : ''}`} data-testid="canvas-dropzone"
          onDragOver={(e) => { if (!p.dragType) return; e.preventDefault(); setHotGap('APPEND'); }}
          onDragLeave={() => setHotGap((h) => (h === 'APPEND' ? null : h))}
          onDrop={(e) => { e.preventDefault(); setHotGap(null); dropTo(null, e); }}
        >
          <div className="big"><i className="fa-solid fa-hand-pointer" /></div>
          <div className="t1">链为空 · 从右侧模型库拖入卡片添加第一个候选</div>
          <div className="t2 warn-t">保存前该别名的调用将返回 model_not_found</div>
        </div>
      </div>
    </div>
  ) : (
    <div className="pipeline-zone" ref={zoneRef} onDragOver={zonePan}
      onWheel={(e) => {
        if (!(e.ctrlKey || e.metaKey)) return;
        e.preventDefault();
        setZoom((z) => clampZoom(z, e.deltaY < 0 ? 0.1 : -0.1));
      }}>
      <div className="zoom-wrap" ref={wrapRef} style={{ transform: `scale(${zoom})`, transformOrigin: zoom > 1 ? 'top left' : 'top center' }}>
        <CanvasWires boxes={boxes} width={(pipelineRef.current?.offsetWidth ?? 0)} height={(pipelineRef.current?.offsetHeight ?? 0)} />
        <div
          className="pipeline" ref={pipelineRef}
          onDragOver={(e) => {
            if (!p.dragType) return;
            e.preventDefault();
            setHotGap(targets.length); // 悬空 = 追加到链尾
          }}
          onDrop={(e) => {
            if (!p.dragType) return;
            e.preventDefault();
            setHotGap(null);
            dropTo(targets.length, e);
          }}
        >
          <div className="endpoint">IN</div>
          {gapEl(0)}
          {targets.slice(0, -1).map((t, i) => (
            <Fragment key={`c${i}`}>
              {nodeEl(t, i)}
              {gapEl(i + 1)}
            </Fragment>
          ))}
          {/* 末节点 + 出口槽位 + OUT 原子组（防 OUT 孤行换行） */}
          <span style={{ display: 'inline-flex', alignItems: 'center', flex: 'none' }}>
            {nodeEl(targets[targets.length - 1], targets.length - 1)}
            {gapEl(targets.length)}
            <div className="endpoint">OUT</div>
          </span>
        </div>
      </div>
    </div>
  );

  const nodePanel = p.selectedNode >= 0 && p.draft && p.draft.targets[p.selectedNode] && (() => {
    const t = p.draft.targets[p.selectedNode];
    const ch = chById(t.channelId);
    const md = mdById(t.modelId);
    if (!ch || !md) return null;
    const i = p.selectedNode;
    return (
      <NodePanel
        channel={ch} model={md} target={t} index={i}
        onWeight={(v) => p.onDraftChange({ ...p.draft!, targets: p.draft!.targets.map((x, j) => (j === i ? { ...x, weight: v } : x)) })}
        onDegraded={() => p.onDraftChange({ ...p.draft!, targets: p.draft!.targets.map((x, j) => (j === i ? { ...x, degraded: x.degraded ? 0 : 1 } : x)) })}
        onRemove={() => p.onRemoveNode(i)}
      />
    );
  })();

  return (
    <section className="panel canvas-panel" aria-label="画布">
      {isDrafting ? (
        <>
          <div className="canvas-head">
            <span style={{ fontSize: 15, fontWeight: 700 }}>新建路由链</span>
            {p.dirty && <span className="dirty-hint show"><span className="dirty-dot" />未保存</span>}
            <span style={{ flex: 1 }} />
            {zoomCtrl}
            <button type="button" className="btn-ghost" aria-label="取消新建" onClick={p.onCancelCreate}>取消</button>
            <button type="button" className="btn-primary" aria-label="创建并保存" onClick={p.onSave}>
              <i className="fa-solid fa-floppy-disk" />&nbsp;创建并保存（热生效）
            </button>
          </div>
          <div className="draft-grid">
            <div className="draft-field">
              <label className="req">对外模型别名 <span className="en">alias · 下游调用身份，唯一且创建后不可改</span></label>
              <input className="mono" style={{ fontFamily: 'var(--mono)' }} placeholder="如 gpt-4o-mini" aria-label="对外模型别名"
                value={p.draft?.alias ?? ''} onChange={(e) => p.onAliasInput(e.target.value)} />
            </div>
            <div className="draft-field">
              <label>路由名称 <span className="en">name · 默认跟随别名</span></label>
              <input placeholder="如 文本主力链" aria-label="路由名称"
                value={p.draft?.name ?? ''} onChange={(e) => p.onDraftChange({ ...p.draft!, name: e.target.value })} />
            </div>
            <div className="draft-field">
              <label>单请求最大切换 <span className="en">max_failover</span></label>
              <input className="mono" style={{ fontFamily: 'var(--mono)', width: 120 }} type="number" min={1} max={10} aria-label="单请求最大切换"
                value={p.draft?.maxFailover ?? 3} onChange={(e) => p.onDraftChange({ ...p.draft!, maxFailover: +e.target.value || 3 })} />
            </div>
            <div className="draft-field">
              <label>备注 <span className="en">remark</span></label>
              <input placeholder="用途说明" aria-label="备注"
                value={p.draft?.remark ?? ''} onChange={(e) => p.onDraftChange({ ...p.draft!, remark: e.target.value })} />
            </div>
          </div>
        </>
      ) : (
        <>
          <div className="canvas-head">
            <input className="name-input" aria-label="路由名称" value={p.draft?.name ?? ''}
              onChange={(e) => p.onDraftChange({ ...p.draft!, name: e.target.value })} />
            <span className="alias-pill">{p.route?.alias}</span>
            <span className={`status-pill ${p.route?.status ? 'status-on' : 'status-off'}`}>{p.route?.status ? '启用' : '停用'}</span>
            {refCount > 0 && <span className="ref-chip">被 {refCount} 个应用/密钥引用</span>}
            {p.dirty && <span className="dirty-hint show"><span className="dirty-dot" />未保存</span>}
            <span style={{ flex: 1 }} />
            {zoomCtrl}
            <button type="button" className="btn-primary" aria-label="保存路由链" onClick={p.onSave}>
              <i className="fa-solid fa-floppy-disk" />&nbsp;保存（热生效）
            </button>
          </div>
          {refCount > 0 && p.dirty && (
            <div className="ref-warn show">该链被 {refCount} 个应用/密钥引用，保存热生效后 5s 内即时影响这些调用</div>
          )}
          <div className="canvas-attrs">
            <span className="attr-item">
              <span className="lb">候选</span>
              <span style={{ color: 'var(--brand)', fontFamily: 'var(--mono)' }}>{targets.length}</span>
              {deg > 0 && <span className="deg-pill">{deg} 降级</span>}
            </span>
            <span className="attr-item">
              <span className="lb">单请求最大切换 <span className="en">max_failover</span></span>
              <input className="num-input" type="number" min={1} max={10} aria-label="max_failover"
                value={p.draft?.maxFailover ?? 3} onChange={(e) => p.onDraftChange({ ...p.draft!, maxFailover: +e.target.value || 3 })} />
            </span>
            <span className="attr-item" style={{ flex: 1, minWidth: 180 }}>
              <span className="lb">备注 <span className="en">remark</span></span>
              <input className="text-input" style={{ flex: 1 }} aria-label="remark" placeholder="用途说明"
                value={p.draft?.remark ?? ''} onChange={(e) => p.onDraftChange({ ...p.draft!, remark: e.target.value })} />
            </span>
          </div>
        </>
      )}
      {chainArea}
      {nodePanel}
      <div className="canvas-hint">
        <span><b>拖入模型卡片</b>追加 / 落到两节点之间插入</span>
        <span>· <b>拖动节点</b>换序（靠前 = 先试，priority 自动按位置重排）</span>
        <span>· <b>点节点</b>改 weight / degraded / 删除</span>
        <span>· 链满一行自动换行弯曲</span>
        <span>· 拖到画布边缘自动平移</span>
        <span>· <b>Ctrl+滚轮</b> 或头部控件缩放</span>
        <span>· 已入链的模型卡片置灰不可重复拖</span>
      </div>
    </section>
  );
}
