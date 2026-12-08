import { describe, it, expect } from 'vitest';
import { reassignPriorities, isDuplicateTarget, moveTarget } from './canvasLogic';
import type { RouteTargetDraft } from './types';

// 造数：仅带身份键与最小字段，weight/degraded 透传即可
const t = (channelId: number, modelId: number, extra?: Partial<RouteTargetDraft>): RouteTargetDraft => ({
  channelId, modelId, weight: 100, degraded: 0, ...extra,
});

describe('reassignPriorities — 优先级按画布位置派生（data-model.md §1 RouteTarget.priority）', () => {
  it('第 i 位优先级 = (i+1)*100', () => {
    const targets = [t(1, 11), t(3, 31), t(2, 21)];
    const out = reassignPriorities(targets);
    expect(out.map((x) => x.priority)).toEqual([100, 200, 300]);
  });

  it('透传 weight/degraded 等其余字段，不改动原数组', () => {
    const targets = [t(1, 11, { weight: 70, degraded: 1 })];
    const out = reassignPriorities(targets);
    expect(out[0].weight).toBe(70);
    expect(out[0].degraded).toBe(1);
    expect(targets[0].priority).toBeUndefined();
  });
});

describe('isDuplicateTarget — 渠道×模型 收录身份键防重（data-model.md §1 RouteTarget）', () => {
  it('同渠道同模型已存在 → true', () => {
    const targets = [t(1, 11), t(2, 21)];
    expect(isDuplicateTarget(targets, 1, 11)).toBe(true);
  });

  it('同模型 id 不同渠道 → false（身份键是二元组，不是单 id）', () => {
    const targets = [t(1, 11)];
    expect(isDuplicateTarget(targets, 3, 11)).toBe(false);
  });

  it('空链 → 永不重复', () => {
    expect(isDuplicateTarget([], 1, 11)).toBe(false);
  });
});

describe('moveTarget — 拖拽换序（落点为间隙下标）', () => {
  it('链首拖到链尾：from=0, to=2 → [B, C, A]', () => {
    expect(moveTarget([t(1, 1), t(2, 2), t(3, 3)], 0, 2).map((x) => x.modelId)).toEqual([2, 3, 1]);
  });

  it('链尾拖到链首：from=2, to=0 → [C, A, B]', () => {
    expect(moveTarget([t(1, 1), t(2, 2), t(3, 3)], 2, 0).map((x) => x.modelId)).toEqual([3, 1, 2]);
  });

  it('from === to（落回原位）→ 原顺序不变', () => {
    const targets = [t(1, 1), t(2, 2)];
    expect(moveTarget(targets, 1, 1).map((x) => x.modelId)).toEqual([1, 2]);
  });

  it('中间节点后移：from=0, to=1 → [B, A, C]', () => {
    expect(moveTarget([t(1, 1), t(2, 2), t(3, 3)], 0, 1).map((x) => x.modelId)).toEqual([2, 1, 3]);
  });
});

/* ═══════ Cycle B：草稿态 · 校验 · 落库 payload · 筛选 ═══════ */
import { toDraft, newDraft, appendTarget, insertTarget, buildTargetsPayload,
         buildUpdatePayload, buildCreatePayload, validateAlias, followName,
         filterRoutes, filterModels, inChainKeysOf, clampZoom, edgePanDelta } from './canvasLogic';
import type { RouteView } from './types';

const routeFixture: RouteView = {
  id: 1, alias: 'glm-4-flash', name: '文本主力链', maxFailover: 3, status: 1, remark: '主力', refCount: 2,
  targets: [
    { channelId: 1, modelId: 11, priority: 100, weight: 100, degraded: 0, enabled: 1 },
    { channelId: 3, modelId: 31, priority: 200, weight: 100, degraded: 1, enabled: 1 },
  ],
};

describe('toDraft / newDraft — 编辑缓冲（data-model.md §2）', () => {
  it('toDraft 深拷贝候选且剥离 priority（派生值不入缓冲）、透传 enabled', () => {
    const d = toDraft(routeFixture);
    expect(d.name).toBe('文本主力链');
    expect(d.maxFailover).toBe(3);
    expect(d.targets[0]).toEqual({ channelId: 1, modelId: 11, weight: 100, degraded: 0, enabled: 1 });
    expect('priority' in d.targets[0]).toBe(false);
  });

  it('toDraft 改缓冲不影响原路由（深拷贝）', () => {
    const d = toDraft(routeFixture);
    d.targets[0].weight = 55;
    expect(routeFixture.targets[0].weight).toBe(100);
  });

  it('newDraft：空串别名/名称跟随起点、maxFailover=3、空链', () => {
    expect(newDraft()).toEqual({ alias: '', name: '', maxFailover: 3, remark: '', targets: [] });
  });
});

describe('appendTarget / insertTarget — 拖拽组链数组原语', () => {
  it('appendTarget 追加到链尾，新候选 weight=100、degraded=0', () => {
    const out = appendTarget(toDraft(routeFixture).targets, 2, 21);
    expect(out.length).toBe(3);
    expect(out[2]).toEqual({ channelId: 2, modelId: 21, weight: 100, degraded: 0 });
  });

  it('insertTarget 落到下标 1（第 1、2 节点之间），原 1、2 位后移', () => {
    const out = insertTarget(toDraft(routeFixture).targets, 1, 2, 21);
    expect(out.map((x) => x.modelId)).toEqual([11, 21, 31]);
  });

  it('insertTarget 下标越界按追加处理', () => {
    const out = insertTarget(toDraft(routeFixture).targets, 99, 2, 21);
    expect(out.length).toBe(3);
    expect(out[2].modelId).toBe(21);
  });
});

describe('buildTargetsPayload / buildUpdatePayload / buildCreatePayload — 保存形态（contracts/admin-api.md）', () => {
  it('buildTargetsPayload：routeId + priority 按位置重排 (i+1)*100', () => {
    const d = toDraft(routeFixture);
    d.targets = moveTarget(d.targets, 1, 0);
    const p = buildTargetsPayload(1, d.targets);
    expect(p.routeId).toBe(1);
    expect(p.targets.map((x) => x.priority!)).toEqual([100, 200]);
    expect(p.targets[0].modelId).toBe(31);
  });

  it('buildUpdatePayload：不带 status（FR-022 停用路由编辑保存不改状态）；name 空串回退 alias', () => {
    const d = toDraft(routeFixture);
    d.name = '  ';
    const p = buildUpdatePayload(routeFixture, d);
    expect(p).toEqual({ id: 1, name: 'glm-4-flash', maxFailover: 3, remark: '主力' });
    expect('status' in p).toBe(false);
  });

  it('buildCreatePayload：status=1 + alias 必为去除首尾空格后的值', () => {
    const d = newDraft();
    d.alias = '  smoke-01 ';
    d.name = '冒烟';
    expect(buildCreatePayload(d)).toEqual({ alias: 'smoke-01', name: '冒烟', maxFailover: 3, remark: '', status: 1 });
  });
});

describe('validateAlias — 必填 + 全库唯一（FR-010）', () => {
  it('空/纯空白 → 必填错误', () => {
    expect(validateAlias('', ['a'])).toBe('请填写对外模型别名（alias）');
    expect(validateAlias('   ', ['a'])).toBe('请填写对外模型别名（alias）');
  });

  it('与既有别名（忽略首尾空白比较）冲突 → 唯一性错误', () => {
    expect(validateAlias('glm-4-flash', ['glm-4-flash'])).toBe('别名 glm-4-flash 已存在（alias 唯一）');
    expect(validateAlias('  glm-4-flash ', ['glm-4-flash'])).toBe('别名 glm-4-flash 已存在（alias 唯一）');
  });

  it('合法新别名 → 空串（无错误）', () => {
    expect(validateAlias('smoke-01', ['glm-4-flash'])).toBe('');
  });
});

describe('followName — 名称跟随别名直到手动改过', () => {
  it('未手动改过 → 名称 = 别名', () => {
    expect(followName('abc', false, '旧名')).toBe('abc');
  });
  it('手动改过 → 名称保持不动', () => {
    expect(followName('abc', true, '旧名')).toBe('旧名');
  });
});

describe('filterRoutes — 路由区关键字过滤（名称/别名，FR-002）', () => {
  const routes = [routeFixture, { ...routeFixture, id: 5, alias: 'exp-link-01', name: '实验链' }];
  it('空关键字 → 全量', () => {
    expect(filterRoutes(routes, '')).toHaveLength(2);
  });
  it('命中名称或别名（大小写不敏感）', () => {
    expect(filterRoutes(routes, '文本').map((r) => r.id)).toEqual([1]);
    expect(filterRoutes(routes, 'EXP').map((r) => r.id)).toEqual([5]);
  });
  it('无命中 → 空数组', () => {
    expect(filterRoutes(routes, 'zzz')).toEqual([]);
  });
});

describe('filterModels / inChainKeysOf — 模型区筛选与已入链置灰判定源（FR-011/FR-014）', () => {
  const models = [
    { id: 11, channelId: 1, modelName: 'glm-4-flash', capability: 'chat', contextLength: 128000, priceIn: 0, priceOut: 0, status: 1 },
    { id: 13, channelId: 1, modelName: 'glm-4.1v', capability: 'vision', contextLength: 128000, priceIn: 0, priceOut: 0, status: 0 },
    { id: 31, channelId: 3, modelName: 'Qwen/Qwen2.5-7B-Instruct', capability: 'chat', contextLength: 32000, priceIn: 0, priceOut: 0, status: 1 },
  ];
  it('inChainKeysOf：渠道:模型 键集合', () => {
    expect(inChainKeysOf(toDraft(routeFixture).targets)).toEqual(new Set(['1:11', '3:31']));
  });
  it('关键字 + 能力叠加（已入链模型保留展示，置灰归 ModelLibrary 渲染层）', () => {
    const out = filterModels(models, { kw: 'glm', cap: 'vision' });
    expect(out.map((m) => m.id)).toEqual([13]);
  });
  it('kw 空且 cap=all → 全量（含已入链模型，FR-014 置灰可见）', () => {
    expect(filterModels(models, { kw: '', cap: 'all' }).map((m) => m.id)).toEqual([11, 13, 31]);
  });
});

describe('clampZoom / edgePanDelta — 画布缩放与边缘平移（FR-018/FR-021）', () => {
  it('clampZoom：50%–150% 步进 10% 并钳制', () => {
    expect(clampZoom(1, 0.1)).toBe(1.1);
    expect(clampZoom(1.45, 0.1)).toBe(1.5);
    expect(clampZoom(0.55, -0.1)).toBe(0.5);
    expect(clampZoom(1, 0.05)).toBe(1.1); // 累计浮点按 10% 档位归整
  });

  it('edgePanDelta：右缘/底缘 52px 内步进 18px，安全区不动', () => {
    const rect = { left: 0, top: 0, right: 800, bottom: 600, width: 800, height: 600 };
    expect(edgePanDelta(rect, 790, 300)).toEqual({ dx: 18, dy: 0 });
    expect(edgePanDelta(rect, 400, 592)).toEqual({ dx: 0, dy: 18 });
    expect(edgePanDelta(rect, 10, 300)).toEqual({ dx: -18, dy: 0 });
    expect(edgePanDelta(rect, 400, 300)).toEqual({ dx: 0, dy: 0 });
    expect(edgePanDelta(rect, 700, 8)).toEqual({ dx: 0, dy: -18 });
  });
});

/* ═══════ Cycle C：连线几何（FR-020，research.md D3/D9） ═══════ */
import { computeWireSegments } from './canvasLogic';
import type { WireBox } from './canvasLogic';

const box = (left: number, top: number, width = 172, height = 86): WireBox => ({ left, top, width, height });

describe('computeWireSegments — 卡片到卡片连续连线', () => {
  it('空/单元素 → 无连线', () => {
    expect(computeWireSegments([], 800)).toEqual([]);
    expect(computeWireSegments([box(0, 0)], 800)).toEqual([]);
  });

  it('同行等高 → 水平直线，终点留 1.5px 给箭头', () => {
    const segs = computeWireSegments([box(0, 100), box(202, 100)], 800);
    expect(segs).toEqual(['M172 143 L200.5 143']);
  });

  it('同行不同高度（垂直重叠>10px）→ S 曲线（flex 垂直居中场景）', () => {
    const a = box(0, 6, 172, 86);   // 中心 y=49
    const b = box(202, 22, 172, 68); // 中心 y=56，重叠 68px
    const segs = computeWireSegments([a, b], 800);
    expect(segs).toHaveLength(1);
    expect(segs[0]).toMatch(/^M172 49 C187 49 187 56 200\.5 56$/);
  });

  it('跨行 → 沟槽绕行：右缘 xm=W-10 下行、行间沟槽中线左行至 xL=10、再下行入卡', () => {
    const a = box(2, 22, 172, 68);   // 行1 中心 y=56，右缘 174
    const b = box(2, 248, 172, 68);  // 行2 中心 y=282
    const segs = computeWireSegments([a, b], 706);
    expect(segs).toHaveLength(1);
    const d = segs[0];
    expect(d).toContain('M174 56 L688 56');       // 右行至 xm-r（xm=696, r=8）
    expect(d).toContain('Q696 56 696 64');        // 右上圆角
    expect(d).toContain('L696 161');              // 下行至沟槽中线上方（gy=(90+248)/2=169，-r）
    expect(d).toContain('Q696 169 688 169');      // 右下圆角入沟槽
    expect(d).toContain('L18 169');               // 沟槽左行至 xL+r
    expect(d).toContain('Q10 169 10 177');        // 左上圆角下行
    expect(d).toContain('Q10 282 18 282');        // 左下圆角入行2中心
    expect(d.endsWith('L0.5 282')).toBe(true);    // 进入行首卡左缘（bx=2 → 0.5）
  });

  it('flex 垂直居中陷阱回归：top 差大但垂直重叠 >10 → 仍判同行（不得误走跨行绕行）', () => {
    const a = box(0, 22, 172, 68);  // 22..90
    const b = box(202, 6, 172, 86); // 6..92，重叠 68px
    const segs = computeWireSegments([a, b], 800);
    expect(segs[0]).toMatch(/^M172 56 C/); // S 曲线，而非沟槽路径
  });

  it('四元素两行 → 段数 = 元素数 - 1', () => {
    const boxes = [box(0, 0), box(202, 0), box(0, 200), box(202, 200)];
    expect(computeWireSegments(boxes, 800)).toHaveLength(3);
  });
});
