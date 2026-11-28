# Proposal

## Why

当前上游厂商清单硬编码在前端 `web/src/providers.ts`（5 项）与后端适配器注册表中，控制台无法维护新厂商：用户想接入月之暗面、OpenRouter 等新厂商时，只能改代码重新发版；新增渠道时「上游厂商」下拉也永远只有这 5 项，无法选择未内置的厂商。

## What Changes

- 新增数据库表 `gw_provider`（厂商主数据：code/显示名/适配器类型/默认 base_url/默认凭据变量名/状态），种子数据回填现有 5 家厂商，存量 `gw_channel.provider` 数据无需迁移。
- 管理面新增厂商 CRUD API：`GET/POST/PUT/DELETE /api/admin/providers`（JWT + 审计），删除时若存在引用该厂商的渠道则拒绝。
- 数据面/管理面的上游分发改为「渠道 provider → 厂商记录 adapter 字段 → LlmUpstreamRegistry」，厂商记录的 `adapter` 从 5 种已知适配器中选择（默认 `openai_compat`），使新增厂商可直接承载真实流量；4 处 registry 解析点（ConfigCache、FailoverEngine、ChannelController 探活/状态）统一走该解析。
- 控制台左侧菜单新增「厂商管理」页面（`/providers`）：厂商列表 + 新建/编辑/删除/启停。
- 新增渠道/编辑渠道表单的「上游厂商」下拉改为读取 `GET /api/admin/providers`（仅启用项），选择厂商后 base_url 与凭据引用**自动填充**厂商默认值（手动改写不覆盖、编辑留空回填），并提示密钥已存于根 `.env` 无需填明文，替换硬编码 `PROVIDERS`。
- 厂商编码放开大小写限制：接受大小写字母/数字/短横线/下划线（前端原校验仅限小写）；长度仍受 `gw_channel.provider VARCHAR(16)` 约束为 ≤16 位，唯一性按库排序规则 `utf8mb4_unicode_ci` 大小写不敏感判定。
- 新建/编辑厂商时除环境变量名外可直接录入该厂商 API Key：保存后由后端**原子写入工作区根 `.env`**（同名变量更新、否则追加，保留文件其余行），管理员无需手工编辑该文件；密钥 MUST NOT 入库、MUST NOT 经任何接口回显、MUST NOT 出现在审计入参快照（脱敏）。
- 新录入密钥**免重启即时生效**：`CredentialResolver` 在进程环境变量缺失时回退解析根 `.env`，配合 `configCache.invalidate()` 热生效（进程 `System.getenv` 拿不到运行中追加的变量，仅写文件不改解析则需重启）。
- 渠道页交互增强：渠道卡片**默认折叠**（头部常显名称/编码/厂商/状态/凭据/操作，展开显示模型表，支持全部展开/收起）；工具栏**关键字检索**（覆盖 code/名称/厂商/base_url/模型名，实时过滤）；探测结果改为卡片内**独立反馈行**（长错误自动换行，修复原头部内联长文本溢出卡片边界与相邻卡片重叠的问题）。
- 同步更新 prototype/ 原型页与 React 页面（遵循原型先行 → 1:1 还原惯例）。
- **BREAKING**：`LlmUpstreamRegistry.get(provider)` 语义变为按厂商记录的 adapter 解析——未知 provider（厂商记录不存在）的渠道将无法通过探测/路由（此前 openai_compat 兜底行为移除，改为显式厂商记录）。

## Capabilities

### New Capabilities

- `provider-management`: 上游厂商主数据的管理面维护（CRUD/启停/引用保护/审计）与渠道表单的厂商下拉数据源。
- `channel-console`: 渠道页展示与检索（卡片折叠、关键字过滤、探测反馈行）。

### Modified Capabilities

（无——`openspec/specs/` 当前为空，无可修改的既有 capability；本变更涉及的渠道/数据面行为以新 capability 承载，与渠道本身的交互在 delta 中以场景约定。）

## Impact

- **DB**：`server/gateway-dao/src/main/resources/sql/schema.sql` 新增第 13 张表 `gw_provider`；`seed.sql` 回填 5 家厂商；线上库需执行增量 DDL。
- **后端**：新增 `GwProvider` 实体/Mapper/`ProviderController`；`LlmUpstreamRegistry`、`ConfigCache`、`FailoverEngine`、`ChannelController` 的 provider→adapter 解析链路调整；`AuditService` 审计动作新增；`CredentialResolver` 增加根 `.env` 回退读取；新增根 `.env` 原子写组件（文件锁 + 保留原有行）；审计切面对入参 `apiKey` 字段脱敏；新增配置项 `llm-gateway.env-file`（指向工作区根 `.env` 绝对路径，`start.sh` 传入）。
- **前端**：`Shell.tsx` 菜单 + 路由新增 `/providers`；新页面 `pages/Providers.tsx`；`Channels.tsx` 表单下拉改读 API + 卡片折叠/检索/探测反馈行；`providers.ts` 退化为 fallback/类型定义；厂商表单放开 code 大小写校验并新增「API Key」密码字段（选填）。
- **原型**：`prototype/` 新增厂商管理页并同步 index 导航。
- **兼容性**：不新增端口/中间件；JSON 仍用 fastjson2；现有 4 条种子渠道与 12 表数据不受影响；根 `.env` 写入仅在管理员保存厂商且填写了 API Key 时发生（开发期不新增任何厂商密钥，验收仅用假值并按工作区 AGENTS 第六节脱敏登记）。
