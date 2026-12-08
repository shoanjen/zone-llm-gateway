# Phase 0 Research: 应用与密钥页表格化

> 所有技术决策均落在 2026-12-07「渠道与模型页表格化」批次已验证的先例内；无 NEEDS CLARIFICATION 残留（头脑风暴已裁决列布局/操作/范围）。

## D1: 表格实现方式 — 页内 inline `gw-table`（不抽共享组件）

- **Decision**: 与 `Channels.tsx` 同款：`gw-card` 内 `<table class="gw-table">` + `<thead>` 固定（状态左/操作右）+ `Pager` 置于卡片底部内侧，样式走 `tokens.css` 既有 `gw-table` 类。
- **Rationale**: 全仓现有三处表格列表（Channels 页、KeysDrawer、ModelsDrawer）均为 inline gw-table；两处页面级使用尚不满足抽取阈值，且 12-07 批次评审遗留 5 项 Minor 未含组件抽取裁决，本批不扩面。
- **Alternatives considered**:
  - antd `<Table>`：破坏既定暗色审美与列自定义交互（1:1 对齐 zone-api-gateway 审美基准的既定裁决），弃。
  - 抽取 `GwDataTable` 共享组件：收益需 ≥3 处页面级使用才成立，当前为第 2 处，推迟到第三个表格页出现时再议。

## D2: 列显隐自定义 — 复制渠道页模式，localStorage 键 `gw.apps.columns`

- **Decision**: `COLUMN_DEFS` 常量 + `hiddenCols` state + Popover/Checkbox「列设置」按钮；初始化时 `JSON.parse(localStorage)` 并过滤未知列码，脏数据回退全显；每次变更写回 localStorage。
- **Rationale**: 与 `gw.channels.columns` 完全同构，行为可预期；FR-010 要求的「记住 + 回退」天然满足。
- **Alternatives considered**: 服务端用户偏好存储——违反 FR-012（后端契约零变化），弃。

## D3: 日配额列 — 迷你进度条 + 百分比文本（保留卡片签名视觉）

- **Decision**: 单元格内 60–80px 宽进度条（`--bg-elevated` 底 + 阈值色填充）+ `日 x.x% / 配额值` 文本；`dailyTokenQuota > 0` 才渲染进度条，否则「不限」；着色沿用现卡片逻辑 `p>=80 → --danger`、`p>=50 → --warning`、否则 `--success`。
- **Rationale**: 配额消耗是该页核心监控信息，纯文本会丢一眼可读性；现有 `/quota/usage` 数据已按 appId 映射，零接口改动。
- **Alternatives considered**: 纯文本百分比列（信息降级，弃）；独立环形图（密表内过重，弃）。

## D4: 操作列 — 四个全图标 mini 按钮（无下拉）

- **Decision**: `签发密钥 fa-key` / `接入示例 fa-code` / `默认路由 fa-apartment` / `启停 fa-power-off`，均 `btn-ghost` mini（`fontSize:11, padding:'4px 7px'`）+ `title` 悬浮语义，右对齐。
- **Rationale**: 卡片页操作为「签发按钮 + 更多下拉（2 项）+ 开关」；扁平化后仅 4 个动作，低于渠道页的 5 图标密度，无需 Dropdown；符合 12-07 评审教训「密表操作列全图标 + 弹性列 ellipsis 才能收进容器」。
- **Alternatives considered**: 保留「更多」下拉（多一次点击，图标化后无必要，弃）；文字链接操作（KeysDrawer 内风格，页面级密表用图标更紧凑，弃）。

## D5: 列集合与宽度预算

- **Decision**: 固定列 = 状态（StatusDot+badge）/ 操作；可显隐列 = 名称、编码、限流（`60 · 10` 单元格合并 QPM/并发）、日配额（进度条）、今日用量、月配额、默认链（badge 或 —）、密钥（计数链接）；`minWidth: 1080` + `overflowX: auto` 兜底；名称/编码截断 ellipsis + `title`，备注并入名称 `title`。
- **Rationale**: 与渠道表 `minWidth: 980` 同一密度量级，+100px 换进度条列；弹性列（名称/默认链）承担收缩。
- **Alternatives considered**: QPM/并发拆两列（+1 列挤压进度条，信息价值低，弃）。

## D6: 数据加载 — 维持现有 `load()` 编排不变

- **Decision**: `/apps/page`（page/size/keyword）+ `/quota/usage`（appId→dayUsed 映射，失败静默→占位符）+ routes/channels/models 拉取（路由选择器与链路预览依赖）原样保留；debounce 300ms 回第一页逻辑原样保留；`sizes` 改传 `['10','20','50','100']`（卡片页此前用 Pager 默认 5/10/20/50，FR-002 定为 10 起）。
- **Rationale**: 本批是呈现层重构，数据面行为冻结 = 回归风险最小；`keyCount` 已在 `AppRes` 契约内。
- **Alternatives considered**: 用量按页拉取（契约不变但引入新编排，收益小风险大，弃）。

## D7: 原型同步 — `prototype/pages/apps.html` 表格化（参照 channels.html 先例）

- **Decision**: 原型页应用列表区改为同款 gw-table 形态（含工具条「列设置」按钮、表内空态、卡内分页条、静态 mock 数据），1:1 对应实现；密钥工作台抽屉在原型中的呈现不动。
- **Rationale**: 用户固定工作流「原型→1:1 还原→全链路→全量化测试」；channels.html 已建立原型侧 gw-table/列设置 的书写模式（`toggleColSettings` 等）。
- **Alternatives considered**: 原型不同步（违反 FR-013 与固定工作流，弃）。
