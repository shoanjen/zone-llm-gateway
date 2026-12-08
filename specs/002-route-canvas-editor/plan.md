# Implementation Plan: 路由管理画布化改造（路由区 · 画布 · 模型区）

**Branch**: `002-route-canvas-editor` | **Date**: 2026-12-08 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/002-route-canvas-editor/spec.md`

## Summary

将路由管理页从「卡片列表 + 560px 编辑抽屉」重写为「路由区 / 画布 / 模型区」三区布局：模型卡片按渠道分组拖入画布可视化组成容灾链（线性流水线，位置即优先级），支持追加/插入/换序/节点属性编辑、画布缩放、链满自动换行蛇形布局、卡片到卡片连续连线（跨行沟槽绕行）、拖拽边缘自动平移；新建路由融入画布草稿态一站式创建；已入链/停用渠道在模型区源头置灰防重。**纯前端单页重写，后端零改动**，复用现有管理面接口与签名鉴权，交互与视觉以已交付原型 `prototype/pages/routes.html` 为 1:1 基线。

## Technical Context

**Language/Version**: TypeScript 5.x + React 18（现有 web/ 控制台，Vite 构建）

**Primary Dependencies**: antd 5（Drawer/Modal/消息等既有用法）、Font Awesome 6 图标、`styles/tokens.css` v6 设计令牌（gw-card/btn-primary/badge 等全局类）、`api/client.ts` 签名封装（Zone-Auth-Token + Zone-Access-Token 自动附加）；**不新增第三方依赖**（拖拽/连线/缩放均为自研实现，决策见 research.md D2/D3/D5）

**Storage**: N/A（无本地持久化；全部读写走既有管理面接口）

**Testing**: `tsc` 类型零错（`pnpm build`）+ 浏览器实测走查（项目现行前端验证流程：原型对照 → 全链路 → 全量化测试）+ `scripts/e2e.sh` 回归确认路由相关步骤不受影响

**Target Platform**: 现代桌面浏览器；管理控制台 ≥1200px（<1200px 不在本期范围，见 spec Assumptions）

**Project Type**: web 控制台单页重写（现有 React SPA 内的一页）

**Performance Goals**: 拖拽/缩放交互保持即时跟手（连线重绘在同帧完成，参照原型实测）；模型库一次拉全量（现有接口 size=500 上限，当前模型规模 ≤ 数十）

**Constraints**: 后端零改动；数据面 /v1 契约零变化；管理面签名协议不变（页面经 client.ts 自动附加，零感知）；v6 视觉令牌不改名不新增语义色；既有路由管理能力零回退（spec SC-007）

**Scale/Scope**: 单页 + 一个组件族（约 5-7 个新组件），复用 3 个既有读接口 + 4 个既有写接口

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

`.specify/memory/constitution.md` 为未填充的模板壳（无实际条款）→ 无宪法门禁约束。项目级规范对齐情况：

| 项目规范（AGENTS.md / 既有约定） | 适用性 | 结论 |
|--------------------------------|--------|------|
| fastjson 统一（Java/JVM） | 本特性纯前端，不触碰 Java | N/A |
| DDD 六模块分层 / ArchUnit | 后端零改动 | N/A |
| 管理面动作式 POST + ZoneResult 契约 | 只消费既有端点，契约零变化 | ✅ 兼容 |
| 管理面签名鉴权（@ZoneSignCheck + client.ts 签名） | 页面经既有 client.ts 封装调用 | ✅ 兼容 |
| v6 设计令牌 / zone-api-gateway 审美基准 | 全部复用 tokens.css 既有变量与全局类 | ✅ 兼容 |
| 原型先行工作流（原型→1:1 还原→全链路→全量化测试） | 原型已交付并四轮迭代定稿 | ✅ 就绪 |

**Gate 结果**: PASS（Phase 1 设计完成后复检仍 PASS——设计未引入任何新中间件/新契约/新依赖）。

## Project Structure

### Documentation (this feature)

```text
specs/002-route-canvas-editor/
├── plan.md              # This file
├── research.md          # Phase 0 output：9 项技术决策（D1-D9）
├── data-model.md        # Phase 1 output：前端视图态模型与状态机
├── quickstart.md        # Phase 1 output：端到端验证指南
├── contracts/
│   └── admin-api.md     # Phase 1 output：所消费管理面接口契约（字段零变化基线）
└── tasks.md             # Phase 2 output (/speckit-tasks)
```

### Source Code (repository root)

```text
web/src/
├── pages/
│   └── Routes.tsx                    # 重写：三区容器 + 选中/草稿/脏态编排
├── components/
│   └── routes/                       # 新组件族（本页专用，独立命名空间）
│       ├── RouteList.tsx             #   路由区：列表条目/搜索/行内启停删除
│       ├── RouteCanvas.tsx           #   画布：头部/属性行/流水线区/缩放控件/提示条
│       ├── CanvasNode.tsx            #   节点卡片（含拖拽手柄/选中态/降级态）
│       ├── CanvasWires.tsx           #   连线层（测量式矢量连线：直连/S曲线/沟槽绕行）
│       ├── NodePanel.tsx             #   节点属性面板（weight/degraded/删除）
│       └── ModelLibrary.tsx          #   模型区：渠道分组/搜索/能力筛选/约束置灰
└── styles/tokens.css                 # 只追加画布专用布局类，不动既有令牌语义

prototype/pages/routes.html           # 既有交付物：交互与视觉 1:1 基线（不改动）
```

**Structure Decision**: 纯前端改动落在既有 `web/` 应用内；页面主文件保持在 `pages/`（现有路由注册不变），画布组件族新建 `components/routes/` 子命名空间（较既有 components/ 平铺约定是一次有意的扩展——本页组件量 6 个且强内聚于画布域，平铺会污染全局命名空间；该决定登记于 research.md D10）。后端目录不出现在本计划中（零改动）。

## Complexity Tracking

> Constitution Check 无违规，本节留空。

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| （无） | — | — |
