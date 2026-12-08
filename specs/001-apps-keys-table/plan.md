# Implementation Plan: 应用与密钥页表格化

**Branch**: `001-apps-keys-table` | **Date**: 2026-12-08 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/001-apps-keys-table/spec.md`

## Summary

应用与密钥页的应用列表由「卡片流」改为与渠道页一致的 `gw-table` 表格形态：每行一个应用，状态/操作列固定 + 8 个可显隐列（名称/编码/限流/日配额/今日用量/月配额/默认链/密钥），日配额列保留迷你进度条（50%/80% 阈值着色），行操作全图标（签发密钥/接入示例/默认路由/启停），密钥计数点击打开既有密钥工作台抽屉；服务端分页（10/20/50/100）+ 防抖搜索复用现有接口，后端契约零变化。交付面 = `web/src/pages/Apps.tsx` 重构列表区 + `prototype/pages/apps.html` 1:1 同步；`KeysDrawer.tsx` 行为不变。

## Technical Context

**Language/Version**: TypeScript 5.x + React 18 + Vite（`web/`）；原型为静态 HTML（Tailwind 类 + Font Awesome）

**Primary Dependencies**: antd 5（Input/Modal/Select/InputNumber/Popover/Checkbox/App）、@ant-design/icons、项目内组件 `Pager` / `KeysDrawer` / `StatusDot` / `EmptyState`、`tokens.css` 内既有 `gw-table` 暗色表格样式；零新增依赖

**Storage**: 无新增持久化；列显隐偏好 → 浏览器 localStorage（键 `gw.apps.columns`，脏数据回退全显）；业务数据全部来自既有管理面接口

**Testing**: `tsc` 类型检查零错 + 浏览器走查（验收场景逐条）+ 原型/实现全量真实渲染截图比对（前端无单测框架，与 2026-12-07 渠道表格化批次同口径）

**Target Platform**: 桌面现代浏览器 · 暗色管理控制台（dev：控制台 5209 / server 8215）

**Project Type**: web 前端改造（既有控制台单页列表形态重构）

**Performance Goals**: 单页 ≤100 行表格即时渲染；搜索防抖 300ms；翻页/改条数无卡顿

**Constraints**: 后端契约零变化（FR-012）；`KeysDrawer` 行为不变（FR-007）；密表列宽收敛（minWidth + 横向滚动兜底，操作列全图标）；操作语义与改造前完全一致

**Scale/Scope**: 交付 2 个文件（`Apps.tsx`、`prototype/pages/apps.html`）；删除卡片流布局；列设置/进度条/图标操作为新增 UI 逻辑

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

`.specify/memory/constitution.md` 为未填充模板（占位符），无已登记治理条款；以项目既定约定（AGENTS.md + 2026-12-07 渠道表格化批次先例）作为等效门禁：

| 等效门禁 | 判定 |
|---------|------|
| 原型先行、实现 1:1 对齐原型（用户固定工作流） | ✅ 计划含原型同步（FR-013） |
| 后端契约零变化（spec FR-012） | ✅ 复用现有接口，无新增端点/字段 |
| 复用既有组件与样式（Pager/KeysDrawer/gw-table/StatusDot），零新增依赖 | ✅ 技术上下文已约束 |
| 暗色主题走 token（`var(--*)`），不硬编码色值 | ✅ 沿用渠道页同款样式语言 |
| 前端验证口径：tsc + 浏览器走查 + 原型截图比对 | ✅ quickstart.md 落地 |

Phase 1 设计后复核：无违规（见 research.md D1–D7，均为既有先例内决策）。

## Project Structure

### Documentation (this feature)

```text
specs/001-apps-keys-table/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   └── admin-api-consumed.md
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
web/                          # React 控制台（本特性唯一改造面）
├── src/
│   ├── pages/
│   │   └── Apps.tsx          # 应用列表：卡片流 → gw-table（列设置/分页/全图标行操作/进度条）
│   ├── components/
│   │   ├── KeysDrawer.tsx    # 密钥工作台抽屉：本特性不改动（已是表格+分页）
│   │   ├── Pager.tsx         # 标准分页条：复用（sizes 传 10/20/50/100，移入表格卡片内）
│   │   └── Icons.tsx         # StatusDot：复用（状态列）
│   └── styles/tokens.css     # gw-table 暗色样式：已有，不改动
prototype/
└── pages/apps.html           # 原型 1:1 同步（参照 channels.html 的 gw-table + 列设置模式）
server/                       # 后端六模块：本特性零改动（契约基准见 contracts/admin-api-consumed.md）
```

**Structure Decision**: 单一改造面 `web/src/pages/Apps.tsx`（列表区重构，弹窗/抽屉接线保持）+ 原型页同步；后端与共享组件零改动。

## Complexity Tracking

> Constitution Check 无违规，本节留空。
