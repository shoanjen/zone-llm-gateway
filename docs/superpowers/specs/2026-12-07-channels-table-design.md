# 渠道与模型页 · 卡片表格化设计（2026-12-07 定稿）

## 意图与背景

渠道与模型页（`web/src/pages/Channels.tsx`）现以双列卡片展示渠道，卡片内嵌可展开模型子表。渠道数量增长后（当前 7+，含验收/测试渠道），卡片过拥挤：每卡占半屏宽、头部/凭据条/操作条三层垂直堆叠，模型展开进一步拉长页面。目标形态：**渠道一渠道一行的高密度表格 + 模型工作台抽屉**，与应用与密钥页（Apps + KeysDrawer）交互范式对齐。

## 目标

1. 渠道列表改 gw-table 单行形态，信息一列列摊开，操作收进行尾
2. 模型迁入「模型工作台」抽屉（KeysDrawer 同构）：搜索 + 能力筛选 + **后端分页** + CRUD
3. 渠道列自定义：显隐 + localStorage 持久化
4. 全程不动数据面 `/v1` 与既有管理面契约（`GET /channels/{id}/models` 保留）

## 非目标 / 反目标

- 不做列拖拽排序、不做偏好云端保存（已裁决：显隐 + 本地记住即可）
- 不做渠道分页契约变化（`POST /channels/page` 现状保留）
- 反目标：任何导致渠道行高不恒定的设计（回到卡片拥挤老路）

## 方案取舍（对话已裁决）

| 方案 | 取舍 | 结果 |
|---|---|---|
| A. 表格 + 行展开内嵌模型 | 零跳转，但多渠道同展开页面拉长、模型子表放不下搜索/分页 | 否 |
| B. **表格 + 模型工作台抽屉** | 渠道行恒定最密；抽屉有空间承载搜索/筛选/分页；与 KeysDrawer 范式一致 | ✅ 采纳 |
| 模型分页 | 全量拉取（现状）vs 后端分页 | ✅ 后端分页（owner 裁决：需要） |
| 列自定义 | 显隐+本地 / +拖拽 / +云端 | ✅ 显隐 + localStorage（owner 裁决） |

## 设计明细

### ① 渠道表格（前端）

- 列：`状态(灯+文字) | 名称/编码 | 厂商 | 接口地址 | 凭据 | 模型 N › | 操作(探测/克隆/编辑/启停/删除)`
- 状态四态沿用现有配色（在线绿/拉红/待配置黄/禁用灰）
- 「模型 N ›」整列可点 → 打开模型工作台抽屉
- 操作列右对齐，五个行内动作全保留；单渠道探测结果改 `message` 通知（含延迟/离线原因，2.5s 不再悬挂卡片横条）；批量探测后刷新列表
- 顶栏：搜索（300ms debounce）/ 列设置 / 批量探测 / 新建渠道；「全部展开/收起」随卡片退役
- 分页 10/20/50（对齐 KeysDrawer）

### ② 列自定义（前端）

- 表格右上「列设置」Popover：checkbox 列表（名称、编码、厂商、接口地址、凭据、模型 可显隐；**状态、操作固定不可关**）
- localStorage key：`gw.channels.columns`，JSON 数组存隐藏列 code；默认全显
- 纯前端，无后端改动

### ③ 模型后端分页（后端新增，动作式 POST 全规范）

- 端点：`POST /models/page`（落 ChannelController，类级 `@ZoneSignCheck` 继承）
- Req：`ModelsPageReq extends BaseRequest`——`channelId`(必填 @NotNull)、`page`、`size`、`keyword`(模型名模糊，可选)、`capability`(可选枚举校验)；全字段 `@Schema`
- Res：`PageRes<ModelRes>`（两者均已有，直接复用）
- service：`ChannelAdminService.pageModels(ModelsPageReq)`（接口 javadoc 含 @param/@return/@throws；impl 公共方法一句话 + guard 兜底留痕重抛）
- domain：`ModelRepository` 新增分页查询（channelId + keyword + capability 条件；MyBatis-Plus 分页，参考 `ApiKeyRepository.KeyPageQuery` 先例）
- 测试：service 单测（分页/关键词/能力过滤边界）+ 全量 mvn 绿 + ArchUnit 七条
- e2e：`scripts/e2e.sh` 增 `/models/page` 签名调用一步（python 签名助手现成）
- `GET /channels/{id}/models` 与 `POST /channels/models/create`、`POST /models/update|delete` 均不动

### ④ 模型工作台抽屉（前端，KeysDrawer 同构）

- 标题「模型工作台 · {渠道名} {code}」；模型名搜索 + 能力 Segmented（全部/对话/视觉/向量）+ gw-table（上游模型/能力/上下文/单价 入/出/状态/编辑/删除）+ 新增模型按钮 + Pager(10/20/50)
- `POST /models/page` 加载（签名走 client.ts 既有通道）；新建/编辑模型弹窗复用现有 `ModelFields`
- 模型数据开抽屉时按需加载（取代现在页面加载时的逐渠道 N+1）

## 约束

- 技术栈既定：React 18 + antd 5 + 手写 gw-table（不用 antd Table）；后端 fastjson2（禁 jackson）、MyBatis-Plus、ZoneResult/BIZ 码、/api/admin/v1 前缀
- 签名链照旧（前端 client.ts 自动 stamp+签名；新端点无需前端额外接线）
- 审计：@Audited 标记惰性留任（2026-12-05 owner 裁决），新端点不补审计

## 交付流程（owner 固定工作流）

1. `prototype/pages/channels.html` 先行更新为表格+抽屉形态（1:1 还原基准）
2. 后端 `/models/page` 全链路（domain→service→web→测试）
3. 前端 Channels.tsx 重构 1:1 对齐原型
4. 验收：mvn 全绿 + ArchUnit + tsc + 浏览器全链路走查（抽屉分页/搜索/能力筛选、列显隐刷新后保持、探测通知、CRUD 回归）+ e2e 增步

## 留给实现者的自由度

- 表格列宽/省略策略、空态文案、抽屉宽度（建议 760 对齐 KeysDrawer）
- ModelsPageReq 校验细节（size 上限 100 等）
- 单测断言组织方式
