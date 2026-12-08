import type { DraftState, ModelRow, RouteTargetDraft, RouteView } from './types';

/** 优先级派生：第 i 位 = (i+1)*100（小者先试），不改动原数组（data-model.md §1 RouteTarget.priority） */
export function reassignPriorities(targets: RouteTargetDraft[]): RouteTargetDraft[] {
  return targets.map((t, i) => ({ ...t, priority: (i + 1) * 100 }));
}

/** 渠道×模型 收录身份键防重（二元组判定，FR-014） */
export function isDuplicateTarget(targets: RouteTargetDraft[], channelId: number, modelId: number): boolean {
  return targets.some((t) => t.channelId === channelId && t.modelId === modelId);
}

/** 换序：to 为目标位次下标（落点事件层负责 gap→位次换算），返回新数组不改原数组 */
export function moveTarget(targets: RouteTargetDraft[], from: number, to: number): RouteTargetDraft[] {
  if (from === to || from < 0 || from >= targets.length) return [...targets];
  const pos = Math.max(0, Math.min(to, targets.length - 1));
  const next = [...targets];
  const [moved] = next.splice(from, 1);
  next.splice(pos, 0, moved);
  return next;
}

/* ═══════ 编辑缓冲（data-model.md §2） ═══════ */

/** 既有路由 → 编辑缓冲：深拷贝候选并剥离派生 priority，透传 enabled */
export function toDraft(route: RouteView): DraftState {
  return {
    alias: route.alias,
    name: route.name ?? '',
    maxFailover: route.maxFailover,
    remark: route.remark ?? '',
    targets: route.targets.map(({ channelId, modelId, weight, degraded, enabled }) =>
      ({ channelId, modelId, weight, degraded, enabled })),
  };
}

/** 新建草稿：名称空串起点（跟随别名）、默认单请求最大切换 3 */
export function newDraft(): DraftState {
  return { alias: '', name: '', maxFailover: 3, remark: '', targets: [] as RouteTargetDraft[] };
}

/** 追加到链尾（新候选默认 weight=100、degraded=0） */
export function appendTarget(targets: RouteTargetDraft[], channelId: number, modelId: number): RouteTargetDraft[] {
  return [...targets, { channelId, modelId, weight: 100, degraded: 0 }];
}

/** 插入到下标（越界按追加处理） */
export function insertTarget(targets: RouteTargetDraft[], index: number, channelId: number, modelId: number): RouteTargetDraft[] {
  const next = [...targets];
  const at = Math.max(0, Math.min(index, next.length));
  next.splice(at, 0, { channelId, modelId, weight: 100, degraded: 0 });
  return next;
}

/* ═══════ 保存形态（contracts/admin-api.md） ═══════ */

/** 整链写入 payload：priority 按位置派生 (i+1)*100 */
export function buildTargetsPayload(routeId: number, targets: RouteTargetDraft[]) {
  return { routeId, targets: reassignPriorities(targets) };
}

/** 编辑保存 payload：不携带 status（FR-022 保存不改启停）；name 空串回退 alias */
export function buildUpdatePayload(route: RouteView, draft: DraftState) {
  return {
    id: route.id,
    name: draft.name.trim() || route.alias,
    maxFailover: draft.maxFailover,
    remark: draft.remark,
  };
}

/** 新建 payload：status=1；alias 去首尾空白 */
export function buildCreatePayload(draft: DraftState) {
  const alias = draft.alias.trim();
  return { alias, name: draft.name.trim() || alias, maxFailover: draft.maxFailover, remark: draft.remark, status: 1 };
}

/* ═══════ 校验与跟随（FR-010） ═══════ */

/** alias 校验：必填 + 全库唯一（忽略首尾空白比较）；返回错误文案，''=通过 */
export function validateAlias(alias: string, existingAliases: string[]): string {
  const a = alias.trim();
  if (!a) return '请填写对外模型别名（alias）';
  if (existingAliases.some((x) => x.trim() === a)) return `别名 ${a} 已存在（alias 唯一）`;
  return '';
}

/** 名称跟随别名，直到手动改过（nameTouched 后不再覆盖） */
export function followName(alias: string, nameTouched: boolean, currentName: string): string {
  return nameTouched ? currentName : alias;
}

/* ═══════ 筛选（FR-002 / FR-011） ═══════ */

/** 路由区关键字过滤：名称/别名包含（大小写不敏感）；空关键字全量 */
export function filterRoutes(routes: RouteView[], kw: string): RouteView[] {
  const k = kw.trim().toLowerCase();
  if (!k) return routes;
  return routes.filter((r) => r.name?.toLowerCase().includes(k) || r.alias.toLowerCase().includes(k));
}

/** 已入链键集合：`channelId:modelId`（FR-014 置灰判定源） */
export function inChainKeysOf(targets: RouteTargetDraft[]): Set<string> {
  return new Set(targets.map((t) => `${t.channelId}:${t.modelId}`));
}

/** 模型区筛选：关键字 + 能力（已入链模型保留展示，由 ModelLibrary 置灰标「已入链」，FR-014） */
export function filterModels(models: ModelRow[], opts: { kw: string; cap: string }): ModelRow[] {
  const k = opts.kw.trim().toLowerCase();
  return models.filter((m) =>
    (opts.cap === 'all' || m.capability === opts.cap)
    && (!k || m.modelName.toLowerCase().includes(k)));
}

/* ═══════ 画布缩放与边缘平移（FR-018 / FR-021） ═══════ */

export const ZOOM_MIN = 0.5;
export const ZOOM_MAX = 1.5;

/** 缩放步进：10% 档位归整 + 50%–150% 钳制 */
export function clampZoom(zoom: number, delta: number): number {
  const next = Math.round((zoom + delta) * 10) / 10;
  return Math.min(ZOOM_MAX, Math.max(ZOOM_MIN, next));
}

export const PAN_EDGE = 52;
export const PAN_STEP = 18;

interface PanRect { left: number; top: number; right: number; bottom: number }

/** 拖拽悬停边缘平移增量：边缘 52px 内步进 18px，安全区 {0,0} */
export function edgePanDelta(rect: PanRect, clientX: number, clientY: number): { dx: number; dy: number } {
  let dx = 0;
  let dy = 0;
  if (clientX < rect.left + PAN_EDGE) dx = -PAN_STEP;
  else if (clientX > rect.right - PAN_EDGE) dx = PAN_STEP;
  if (clientY < rect.top + PAN_EDGE) dy = -PAN_STEP;
  else if (clientY > rect.bottom - PAN_EDGE) dy = PAN_STEP;
  return { dx, dy };
}

/* ═══════ 连线几何（FR-020，research.md D3/D9） ═══════ */

export interface WireBox { left: number; top: number; width: number; height: number }

const WIRE_END_GAP = 1.5;   // 线终点距卡片左缘的间隙（箭头贴卡）
const GUTTER_MARGIN = 10;   // 沟槽距容器左右边距
const CORNER_R = 8;         // 圆角半径
const ROW_OVERLAP = 10;     // 同行判定：垂直重叠阈值（flex 垂直居中下同行不同高度卡片 top 不同）

/** 卡片到卡片连续连线：同行直连/高度差 S 曲线；跨行沿行间沟槽绕行（不穿卡片、箭头方向正确） */
export function computeWireSegments(boxes: WireBox[], containerWidth: number): string[] {
  const segs: string[] = [];
  for (let i = 0; i < boxes.length - 1; i++) {
    const a = boxes[i], b = boxes[i + 1];
    const ax = a.left + a.width, ay = a.top + a.height / 2;
    const bx = b.left, by = b.top + b.height / 2;
    const vOverlap = Math.min(a.top + a.height, b.top + b.height) - Math.max(a.top, b.top);
    const sameRow = vOverlap > ROW_OVERLAP;
    if (sameRow) {
      if (Math.abs(ay - by) < 4) {
        segs.push(`M${ax} ${ay} L${bx - WIRE_END_GAP} ${by}`);
      } else {
        const mx = (ax + bx) / 2;
        segs.push(`M${ax} ${ay} C${mx} ${ay} ${mx} ${by} ${bx - WIRE_END_GAP} ${by}`);
      }
    } else {
      const xm = containerWidth - GUTTER_MARGIN, xL = GUTTER_MARGIN, r = CORNER_R;
      const aBottom = a.top + a.height, bTop = b.top;
      const gy = (aBottom + bTop) / 2;           // 行间沟槽中线
      const dir = by > gy ? 1 : -1;
      segs.push(
        `M${ax} ${ay} L${xm - r} ${ay} Q${xm} ${ay} ${xm} ${ay + r}` +
        ` L${xm} ${gy - r} Q${xm} ${gy} ${xm - r} ${gy}` +
        ` L${xL + r} ${gy} Q${xL} ${gy} ${xL} ${gy + dir * r}` +
        ` L${xL} ${by - dir * r} Q${xL} ${by} ${xL + r} ${by}` +
        ` L${bx - WIRE_END_GAP} ${by}`);
    }
  }
  return segs;
}
