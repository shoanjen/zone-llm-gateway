# Phase 1 Data Model: 路由管理画布化改造

> 后端零改动：以下实体即既有管理面契约的**前端视图态投影**（字段名与 contracts/admin-api.md 一一对应，不重命名、不新增字段）。

## 1. 实体（只读数据）

### Channel（渠道）——来自 `POST /channels/page`

| 字段 | 类型 | 视图用途 |
|------|------|----------|
| id | number | 与 Model.channelId 关联 |
| code | string | 分组头与节点卡渠道码展示 |
| name | string | 分组头名称 |
| provider | string | 厂商标识（zhipu/deepseek/siliconflow/openai_compat/mock）→ 分组色点 |
| status | 1\|0\|2 | 启用/停用/待配置 → **≠1 整组置灰不可拖**（FR-013） |

### Model（模型）——来自 `POST /models/page`

| 字段 | 类型 | 视图用途 |
|------|------|----------|
| id | number | 与 RouteTarget.modelId 关联 |
| channelId | number | 所属渠道 → 分组归属 |
| modelName | string | 卡片主标题、节点卡模型名 |
| capability | string | chat/vision/embedding → 能力徽章与筛选 |
| contextLength | number | 「128k」展示（0=未知显示 —） |
| priceIn / priceOut | number | 「¥入/¥出 每M」展示 |
| status | 1\|0 | 停用 → 卡片标「停用」仍可拖（FR-012） |

### Route（路由）——来自 `POST /routes/page`

| 字段 | 类型 | 视图用途 |
|------|------|----------|
| id | number | 选中标识 |
| alias | string | 对外调用身份，**只读**（画布头部药丸展示） |
| name | string | 可编辑（画布头部内联） |
| maxFailover | number | 画布内联编辑（1–10） |
| status | 1\|0 | 路由区状态点/徽标；编辑保存不改它（FR-022） |
| remark | string | 画布内联编辑 |
| refCount | number | 路由区统计 + 引用影响提示（FR-017） |
| targets | RouteTarget[] | 画布流水线数据源 |

### RouteTarget（候选）——Route.targets[]

| 字段 | 类型 | 视图用途 |
|------|------|----------|
| channelId + modelId | number | 节点身份；重复收录判定键（FR-014） |
| priority | number | **派生自画布位置**（第 i 位 = (i+1)×100，保存时生成），不手填不展示为可编辑 |
| weight | number | 节点属性面板可编辑（串行链不生效，面板附口径说明） |
| degraded | 1\|0 | 节点降级标记（琥珀边框 + DEGRADED 徽章） |
| enabled | number | 契约字段，页面上保持原值透传（现行 UI 亦未暴露逐候选启停） |

## 2. 前端视图状态（本页新增，非契约）

### 页面状态机

```text
                     ┌──────────┐  点选路由   ┌──────────┐
        初始（无选中）│ NO_SELECT │──────────→│  EDITING  │ 画布编辑既有链
                     └────┬─────┘           ┌┴──────────┤
                        新建│      保存成功/取消 │
                     ┌────▼─────┐            │  dirty 标志：任何链/表单变更置位
                     │ DRAFTING │────────────┘            保存成功/放弃切换复位
                     │ 草稿态    │  保存成功 → EDITING（新路由）
                     └──────────┘
  守卫：EDITING/DRAFTING 且 dirty 时，「切换路由/新建」必须经确认层（FR-016）
```

| 状态 | 画布内容 | 关键约束 |
|------|----------|----------|
| NO_SELECT | 空态引导（从左侧选择 / 新建） | 模型区无「已入链」置灰 |
| EDITING | 选中链流水线 + 内联表单 + 保存 | 空链可展示但不可保存（FR-015） |
| DRAFTING | 草稿表单 + 空链拖放区 | alias 必填/唯一校验（FR-010） |

### 编辑缓冲（draft）

- EDITING 进入时深拷贝选中路由的 `name/maxFailover/remark/targets`；一切编辑只改缓冲，保存才落库。
- targets 缓冲为**有序数组**，数组下标即容灾顺序（priority 保存时按 (i+1)×100 重排）。
- dirty 标志驱动：未保存徽标、引用影响提示（refCount>0 时）、切换守卫。

## 3. 校验规则（FR 映射）

| 规则 | 来源 | 时机 |
|------|------|------|
| alias 非空 | FR-010 | 草稿保存前 |
| alias 全库唯一 | FR-010 | 草稿保存前（与既有路由集合比对） |
| 链非空 | FR-015 | 任何保存前 |
| 渠道×模型 不重复 | FR-014 | 拖放入链时（源头置灰）+ 保存时（兜底） |
| max_failover ∈ [1,10] | 契约既有校验 | 内联输入框约束 |
| 未保存切换确认 | FR-016 | EDITING/DRAFTING 且 dirty 时切换路由/新建 |

## 4. 保存提交形态（与现行一致）

- **EDITING 保存**：`routes/update`（id + name/maxFailover/remark）→ `routes/targets`（routeId + 有序 targets，priority 重排）。
- **DRAFTING 保存**：`routes/create`（alias/name/maxFailover/remark/status=1）→ `routes/targets`（新 id）。
- 成功反馈语义：热生效（约 5s，契约现状），路由区统计刷新。
