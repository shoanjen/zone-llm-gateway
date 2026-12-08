---
description: "Task list for 路由管理画布化改造（specs/002-route-canvas-editor）"
---

# Tasks: 路由管理画布化改造（路由区 · 画布 · 模型区）

**Input**: Design documents from `/specs/002-route-canvas-editor/`

**Prerequisites**: plan.md ✅ research.md ✅ data-model.md ✅ contracts/admin-api.md ✅ quickstart.md ✅

**Tests**: **TDD 已采纳（2026-12-08 修订，owner 引入 superpowers-test-driven-development）**——测试基线 vitest 2.1.9 + @testing-library/react 16 + jsdom（全部 devDependencies，`pnpm test`），铁律：先写失败测试并亲见失败，再写最小实现。纯逻辑（`canvasLogic.ts`：优先级派生/防重/换序插入/别名校验/连线几何/缩放钳制/筛选）与组件行为（testing-library 渲染断言）一律 RED-GREEN；像素级视觉保真不在自动化断言范围，走 quickstart.md 浏览器对照。每故事 checkpoint（浏览器验证）保留不变。测试文件与实现同目录 `*.test.ts(x)`。

**Organization**: 按用户故事分阶段（US1–US6 对应 spec.md 优先级 P1→P3），每阶段独立可测可交付。

## Format: `[ID] [P?] [Story] Description`

- **[P]**: 可并行（不同文件、无未完成依赖）
- **[USx]**: 所属用户故事（spec.md 中的 User Story 1–6）
- 描述含精确文件路径；引用约束字段时标注 `data-model.md §Entity.field`

## Path Conventions

本特性为既有 web 控制台内的纯前端改造（单应用）：`web/src/` 下作业；后端与 `prototype/` 为零改动基线（原型仅作对照物，不修改）。

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: 组件族目录骨架与共享类型，无行为

- [x] T001 [P] 创建画布组件族目录与空组件骨架：`web/src/components/routes/` 下 `RouteList.tsx`、`RouteCanvas.tsx`、`CanvasNode.tsx`、`CanvasWires.tsx`、`NodePanel.tsx`、`ModelLibrary.tsx`（plan.md Project Structure；仅空壳导出，不接线）
- [x] T002 [P] 定义画布域共享类型 `web/src/components/routes/types.ts`：`ChannelOption`（id/code/name/provider/status）、`ModelRow`（id/channelId/modelName/capability/contextLength/priceIn/priceOut/status/remark）、`RouteView`（含 targets/refCount）、`DraftState`、`PageState = 'NO_SELECT'|'EDITING'|'DRAFTING'`、`DragPayload`——字段与 `data-model.md` §1 实体表逐一对应，禁止重命名契约字段（contracts/admin-api.md 契约不变承诺）

**Checkpoint**: 目录与类型就绪，`pnpm build` 通过（空壳不破坏现有页面）。

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: 数据获取层与页面状态机——阻塞所有用户故事

**⚠️ CRITICAL**: 本阶段完成前不得开始任何用户故事

- [x] T003 实现数据获取 hook `web/src/components/routes/useRoutesData.ts`：挂载时并发拉取 `POST /routes/page`（size 一页拉全）、`POST /channels/page {size:500}`、`POST /models/page {size:500}`（契约见 contracts/admin-api.md；替代现行逐渠道 GET 循环，research.md D6）；暴露 `{routes, channels, models, loading, reload}`；错误走现行 toast 语义（ZoneResult 非 success → client.ts 抛错）
- [x] T004 重写 `web/src/pages/Routes.tsx` 为三区容器骨架：接入 useRoutesData；实现页面状态机 `NO_SELECT/EDITING/DRAFTING` + `dirty` 标志 + 编辑缓冲（深拷贝选中路由 name/maxFailover/remark/targets，见 data-model.md §2 状态机与编辑缓冲）；三区 flex 布局（路由区 256px / 画布 flex-1 / 模型区 300px，独立滚动）；移除旧卡片列表渲染（编辑抽屉/新建 Modal 的完整退役在 T028，本任务先不渲染旧 UI）
- [x] T005 [P] 在 `web/src/styles/tokens.css` 末尾追加画布布局类（`.pipeline-zone/.pipeline/.zoom-wrap/.wire-svg/.node-card/.gap/.endpoint/.inchain-pill` 等本页专用类，样式值取自 `prototype/pages/routes.html` 定稿版）：**只新增类、不改任何既有令牌语义值**（research.md D8）

**Checkpoint**: Foundation ready——页面可打开显示三区空壳与数据加载，`pnpm build` 通过。

---

## Phase 3: User Story 1 - 三区总览与链路可视化预览 (Priority: P1) 🎯 MVP

**Goal**: 打开页面即见三区；点选路由，画布将其链渲染为卡片到卡片连续连线的流水线，不看文档可读出尝试顺序与降级分布

**Independent Test**: 点选一条已知 3 候选（含 1 降级）路由 → 画布节点数/顺序/降级标记与数据一致、连线完整（quickstart.md US1）

### Implementation for User Story 1

- [x] T006 [US1] 实现 `web/src/components/routes/RouteList.tsx`：条目三行布局（状态点+名称 / 别名药丸 / `N候选·N降级·被N引用` 统计行，其中降级数由 `targets[].degraded` 派生、引用数取 `Route.refCount`——data-model.md §1 Route 表）+ 名称/别名关键字过滤（debounce 300ms，沿用现行行为）+ 选中高亮态 + 行内启停/删除按钮位（启停/删除动作接线的完善在 US6，本任务先渲染并接现行 `routes/update {status}` / `routes/delete` 既有调用）
- [x] T007 [US1] 实现 `web/src/components/routes/CanvasNode.tsx` 节点卡：渠道名+渠道码（provider 色点）、模型名、能力徽章、上下文 k 展示、DEGRADED 徽章、priority 位次展示——位次按数组下标派生 `(i+1)*100`（**data-model.md §1 RouteTarget.priority：派生自画布位置，不手填**）；支持选中态/降级态/拖拽中态样式
- [x] T008 [US1] 实现连线层 `web/src/components/routes/CanvasWires.tsx`：渲染后测量节点布局几何绘制卡片到卡片连续连线——同行水平直连或中心差 S 曲线、跨行沟槽绕行（右缘圆角下行→行间空隙左行→左缘下行入行首卡），箭头 marker 指向调用方向；同行判定用垂直重叠（>10px）而非 top 差值；链结构变化与窗口 resize 重绘（research.md D3/D9；FR-019/FR-020）
- [x] T009 [US1] 实现画布组装 `web/src/components/routes/RouteCanvas.tsx`：头部（名称内联编辑、alias 只读药丸——**data-model.md §1 Route.alias 调用身份不可改**、状态徽标、refCount>0 引用徽标）、属性行（max_failover 数字输入 1–10、备注文本）、流水线区（IN/OUT 端点 + 节点 + 间隙槽位）、空链拖放区（含 model_not_found 提示文案，FR-015 展示部分）；dirty 未保存徽标渲染
- [x] T010 [US1] 三区装配进 `web/src/pages/Routes.tsx`：路由区/画布/模型区（模型区本阶段接 ModelLibrary 空态占位）+ NO_SELECT 空态引导（「从左侧选择一条路由链，或点击新建」）

**Checkpoint**: quickstart.md US1 三场景浏览器逐项验证通过（MVP 可独立演示）。

---

## Phase 4: User Story 2 - 拖拽组链：追加 · 插入 · 换序 · 节点属性 (Priority: P1)

**Goal**: 纯拖拽完成链编辑；保存后约 5s 热生效

**Independent Test**: 2 候选链 → 拖入第 3 张（追加）→ 拖第 4 张到 2、3 位之间（插入）→ 拖某节点到链首（换序）→ 保存 → 列表与生效顺序一致（quickstart.md US2）

### Implementation for User Story 2

- [x] T011 [US2] 实现 `web/src/components/routes/ModelLibrary.tsx` 基础版：按渠道分组渲染模型卡（模型名/能力/上下文/单价，字段见 **data-model.md §1 Model**）+ 卡片可拖拽（drag 负载为 channelId+modelId 对——**data-model.md §1 RouteTarget 的收录身份键**）+ 组头（provider 色点/渠道名/渠道码）；搜索与筛选留 US4
- [x] T012 [US2] 画布落点系统（`RouteCanvas.tsx` 槽位 + `pages/Routes.tsx` 落放处理）：模型卡落链尾=追加、落两节点之间=插入，拖拽悬停槽位显示插入指示条；落放时 渠道×模型 重复兜底拦截（**data-model.md §1 RouteTarget.channelId+modelId 收录身份键**，FR-014 兜底半边）；编辑缓冲变更置 dirty
- [x] T013 [US2] 节点拖拽换序（`CanvasNode.tsx` 可拖 + 落点处理）：落点下标重排编辑缓冲 targets，priority 展示位次随新位置重排（**data-model.md §1 RouteTarget.priority 派生规则**）
- [x] T014 [US2] 实现 `web/src/components/routes/NodePanel.tsx`：选中节点弹出属性面板——weight 数字编辑（**data-model.md §1 RouteTarget.weight：仅同优先级并行分流生效，串行链不生效，面板附口径说明**）、degraded 开关（切换即节点降级样式）、删除候选；均为编辑缓冲操作 + dirty
- [x] T015 [US2] 保存闭环（`pages/Routes.tsx`）：`routes/update`（id+name/maxFailover/remark）→ `routes/targets`（routeId + 有序 targets，priority=(i+1)*100 重排——**data-model.md §1 RouteTarget.priority**）两步提交；空链拦截保存（FR-015）；成功反馈含热生效语义；成功后 dirty 复位、路由区统计刷新
- [x] T016 [US2] checkpoint：quickstart.md US2 全场景浏览器验证；**验证后将链改回原状再保存**（保持环境基线）

---

## Phase 5: User Story 3 - 新建路由融入画布（草稿态一站式创建） (Priority: P2)

**Goal**: 新建 → 画布草稿态填表+拖卡，一次保存完成建壳与整链

**Independent Test**: 新建 → 填别名 → 拖 2 卡 → 保存 → 路由区出现新条目、画布转正式态（quickstart.md US3）

### Implementation for User Story 3

- [x] T017 [US3] 草稿态实现（`RouteCanvas.tsx` 草稿分支 + `pages/Routes.tsx` 保存分支）：内联表单（alias 必填+与既有路由集合唯一性预检——**data-model.md §1 Route.alias 全库唯一且创建后不可改**；name 未手动改过时跟随 alias；max_failover；remark）+ 空链拖放区复用；一次保存 = `routes/create`（status=1）→ `routes/targets`（新路由 id）两步
- [x] T018 [US3] 草稿取消/放弃回退（回到 NO_SELECT 或既有选中）+ checkpoint：quickstart.md US3 四场景（含空 alias 阻断、唯一性阻断、成功创建后清理测试路由）

---

## Phase 6: User Story 4 - 模型库：按渠道分组 · 约束可见 (Priority: P2)

**Goal**: 分组/筛选/搜索完善 + 源头防重与渠道状态约束全部可见

**Independent Test**: 分组数=渠道数；待配置渠道整组置灰不可拖；已入链卡置灰；搜索/筛选即时生效（quickstart.md US4）

### Implementation for User Story 4

- [x] T019 [US4] 已入链源头置灰（`ModelLibrary.tsx`）：当前编辑缓冲 targets 收录的 渠道×模型（**data-model.md §1 RouteTarget.channelId+modelId 收录身份键**）对应卡片置灰标「已入链」不可拖；随画布结构变化（追加/删除/切换路由/保存）实时同步——**data-model.md §2 编辑缓冲** 为置灰判定源
- [x] T020 [US4] 渠道状态约束（`ModelLibrary.tsx`）：渠道 status≠1（停用/待配置，**data-model.md §1 Channel.status**）整组置灰 + 组头状态徽标 + 卡片不可拖；模型自身 status=0（**data-model.md §1 Model.status**）卡片标「停用」仍可拖（对齐现行规则，FR-012）
- [x] T021 [US4] 分组折叠 + 能力筛选（全部/对话/视觉/向量）+ 模型名搜索 + 空态提示（FR-011）；checkpoint：quickstart.md US4 场景

---

## Phase 7: User Story 5 - 画布操作体验：缩放 · 换行弯曲 · 边缘平移 (Priority: P3)

**Goal**: 长链与缩放场景下画布全可用

**Independent Test**: 8+ 候选链自动换行蛇形且跨行连线绕行正确；缩放 120% 编辑可用；拖拽悬停边缘画布平移（quickstart.md US5）

### Implementation for User Story 5

- [x] T022 [US5] 缩放系统（`RouteCanvas.tsx` 头部控件 + `pages/Routes.tsx` 状态）：−/%/+/重置控件步进 10%（50%–150%）、Ctrl/⌘+滚轮缩放、缩放原点 >100% 切左上防不可达区（research.md D5）；连线层位于缩放容器内整体等比（FR-018）
- [x] T023 [US5] 拖拽边缘自动平移（`RouteCanvas.tsx` 流水线区 dragover）：指针悬停边缘 52px 内按步进持续平移、回安全区即停（FR-021）
- [x] T024 [US5] 多行蛇形联调（`RouteCanvas.tsx` 流水线 flex-wrap）：末节点+出口槽位+OUT 端点原子组（防 OUT 孤行）；8+ 候选构造链验证换行/绕行连线/换序/插入全交互（research.md D1/D3）；checkpoint：quickstart.md US5 三场景

---

## Phase 8: User Story 6 - 守卫与安全网 (Priority: P3)

**Goal**: 误操作零静默丢失、影响面透明

**Independent Test**: 空链保存被拦；dirty 切换弹确认；被引用链改动显示影响提示；停用路由可编辑保存不改状态（quickstart.md US6）

### Implementation for User Story 6

- [x] T025 [US6] 未保存切换确认层（`pages/Routes.tsx`）：EDITING/DRAFTING 且 dirty 时点选其他路由或新建 → 确认弹层（放弃更改并切换 / 继续编辑），禁止静默丢弃（FR-016；**data-model.md §2 状态机守卫**）
- [x] T026 [US6] 引用影响提示（`RouteCanvas.tsx`）：refCount>0（**data-model.md §1 Route.refCount**）且 dirty 时展示「保存热生效将即时影响 N 个调用」警示条（FR-017）
- [x] T027 [US6] 守卫复核收口（`pages/Routes.tsx`）：停用路由编辑保存不改 status（FR-022，update 不携带 status）；空链/重复兜底在保存路径复核；删除正在编辑的路由（路由区另一入口）后画布回退 NO_SELECT 或下一可用路由，不残留已删内容编辑态；checkpoint：quickstart.md US6 场景

---

## Phase 9: Polish & Cross-Cutting Concerns

**Purpose**: 回归门禁与交付收尾

- [x] T028 清理 `web/src/pages/Routes.tsx` 旧实现残留：编辑抽屉、新建 Modal、逐渠道模型加载循环、无用 import 全部移除（确认无悬空引用）
- [x] T029 回归门禁全项（quickstart.md 回归门禁）：`cd web && pnpm build` tsc 零错；`bash scripts/e2e.sh` 七步全过；既有能力零回退抽查（搜索/启停 /v1/models 同步移除提示/删除确认/改名/max_failover/备注/热生效）；对照 `prototype/pages/routes.html` 截图走查（v6 审美 1:1）
- [x] T030 [P] 契约零 diff 抽查：实现期间对 `contracts/admin-api.md` 七端点请求/响应字段与现网实际调用逐项比对（发现不符以实际契约为准回改文档，不得改后端）；随后走 review-agent 评审

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: 无依赖，T001/T002 可并行
- **Foundational (Phase 2)**: 依赖 Phase 1；T003 → T004（容器接数据）→ T005 可与 T003 并行；**阻塞全部用户故事**
- **US1 (Phase 3)**: 依赖 Phase 2；T006/T007/T008 可并行 → T009（依赖 T007/T008）→ T010
- **US2 (Phase 4)**: 依赖 US1（画布/节点/模型区基础在位）；T011 → T012/T013（可并行，同文件 RouteCanvas 需串行注意——T012 与 T013 都触 RouteCanvas/落点，建议串行）→ T014 → T015 → T016
- **US3 (Phase 5)**: 依赖 US2（保存闭环复用）；T017 → T018
- **US4 (Phase 6)**: 依赖 US2（编辑缓冲在位才有「已入链」判定源）；T019–T021 同文件 ModelLibrary 串行
- **US5 (Phase 7)**: 依赖 US1（连线/流水线在位）；T022/T023 可并行 → T024
- **US6 (Phase 8)**: 依赖 US2/US3（dirty 与保存路径在位）；T025–T027 同文件串行
- **Polish (Phase 9)**: 依赖全部故事完成；T028 → T029；T030 可与 T029 并行

### User Story Dependencies

- US1（P1）：Foundation 后即可独立开工与验收（MVP）
- US2（P1）：依赖 US1 的画布/节点/模型区渲染骨架；验收独立（拖拽闭环自证）
- US3（P2）：依赖 US2 的保存闭环；验收独立（草稿态自证）
- US4（P2）：依赖 US2 的编辑缓冲；验收独立（置灰/筛选自证）
- US5（P3）：依赖 US1 的流水线与连线；验收独立（缩放/换行/平移自证）
- US6（P3）：依赖 US2/US3 的 dirty 与保存路径；验收独立（守卫自证）

### Parallel Opportunities

- Phase 1：T001 ∥ T002
- Phase 2：T005 ∥ (T003 → T004)
- Phase 3：T006 ∥ T007 ∥ T008（不同文件）
- Phase 7：T022 ∥ T023
- Phase 9：T030 ∥ T029
- 单人执行建议按阶段顺序推进（本仓库单人节奏，并行标记留作多代理/多人扩展）

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Phase 1 Setup → Phase 2 Foundational
2. Phase 3 US1 → **STOP & VALIDATE**：quickstart US1 三场景过 = 可视化预览可演示
3. 此时页面已可用（只读预览），编辑仍走旧路径?——否：旧路径已在 T004 移除渲染，故 MVP 交付建议一口气到 US2（编辑闭环）再切换真实使用；US1 独立演示用于阶段确认

### Incremental Delivery

1. Setup + Foundational → 地基
2. US1（预览）→ US2（编辑闭环，功能完整态）→ 每故事过 checkpoint → 增量合入
3. US3/US4（创建与约束）→ US5（规模化体验）→ US6（安全网）→ Polish 门禁

### Notes

- [P] = 不同文件无依赖；同文件任务一律串行
- 每故事 checkpoint 即 quickstart.md 对应场景清单，当场浏览器逐项打勾
- 每个 Phase 完成后可 commit（建议粒度：每故事一 commit）
- 实现期间发现契约与 contracts/admin-api.md 不符：回改文档不改后端（契约不变承诺第 4 条）
