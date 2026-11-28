# Design

## Context

现状（详见 proposal.md - Why）：厂商清单三处硬编码——前端 `providers.ts`、后端 `LlmUpstreamRegistry` 的 5 个适配器 bean、`schema.sql` 的 `gw_channel.provider` 注释。registry 解析点共 4 处：`ConfigCache:129`（启动校验）、`FailoverEngine:332`（路由选路）、`ChannelController:244/249`（探测）、`ChannelController:296/297`（有效状态）。约束见 openspec config context（fastjson2、不新增端口/中间件/密钥、原型先行 1:1）。

## Goals / Non-Goals

**Goals:**
- 厂商成为可维护的主数据，新增厂商不改代码即可在渠道表单中选择并承载流量。
- 4 处 provider→适配器解析收敛为单一解析链路，行为一致可测。
- 前端下拉与占位联动由 API 驱动，硬编码清单退化为离线 fallback。

**Non-Goals:**
- 不做动态加载适配器插件/脚本执行（adapter 仍限 5 种已注册类型）。
- 不改凭据模式语义（ENV_REF/ENCRYPTED 各自含义不变）；密钥仍只存工作区根 `.env`（D7），不引入数据库存明文/密文的厂商级密钥字段（渠道级 ENCRYPTED 保持现状）。
- 不迁移存量渠道数据（provider code 语义保持）。
- 不做厂商级限流/配额/健康分组。

## Decisions

**D1 · 独立 `gw_provider` 表而非扩展渠道表/字典表**
厂商是跨渠道复用的主数据（显示名、默认 base_url、adapter、envKey），与 `gw_channel` 一对多；复用工作区既有 `gw_*` 命名与 MyBatis-Plus 实体/Mapper 惯例。备选「字典表」被否：项目无通用 dict 表，引入会破坏表结构一致性。

**D2 · `adapter` 字段 + `ProviderResolver` 单点解析（用户已确认）**
表结构：`id, code UNIQUE, display_name(中文), adapter, base_url, env_key, status, remark, created_at, updated_at`。
新增 `ProviderResolver`（gateway-core，依赖 `GwProviderMapper` + `LlmUpstreamRegistry`）：`resolve(providerCode) -> Optional<LlmUpstream>` = 厂商记录 → 记录.adapter → registry。4 处解析点全部改走它；`ConfigCache` 启动时将厂商表加载进内存缓存（与渠道/路由缓存同批失效），避免数据面每请求查库。
备选：registry 直接按 provider code 注册动态 key——否，registry 是 Spring bean 静态注册表，运行时改 key 会绕开启动校验且并发不安全。

**D3 · 未知 provider 行为收紧（BREAKING，已在 proposal 标注）**
厂商记录不存在 → 探测返回「未知厂商」、`effectiveStatus` 返回 2（待配置）、`FailoverEngine` 不选中、`ConfigCache` 启动校验告警。此前「openai_compat 兜底」移除：兜底会让打错的 provider code 静默走错协议。存量 4 条种子渠道由 seed 回填厂商记录覆盖，行为不变。

**D4 · API 形状与审计**
`/api/admin/providers`（GET list / POST / PUT {id} / DELETE {id}），复用 `Result<T>`、`@Audited`（action: create/update/delete_provider）、`AuditService.holdBefore`。删除前 `selectCount(gw_channel.provider = code)` 引用保护。adapter 白名单 = `LlmUpstreamRegistry` 已注册 key 集合（新增 `keys()` 暴露，避免第二份硬编码清单）。

**D5 · 前端数据流**
- 新页 `pages/Providers.tsx` + 路由 `/providers` + `Shell.tsx` 菜单项（插在「渠道与模型」之后），复用既有页面骨架/表格/Modal 惯例。
- `Channels.tsx` 表单下拉改 `api('GET','/providers')`（仅 status=1）；选择厂商后 base_url/凭据引用**自动填充**厂商默认值——智能填充规则：字段为空或等于上一厂商默认值时随新厂商刷新，用户自定义值保留；编辑打开时对留空的 ENV_REF 凭据引用回填厂商默认变量名；ENV_REF 下提示「密钥已存于根 .env，无需填明文」。
- 原型为静态页，自动填充属交互行为不在原型复现范围（原型保持字段占位展示）。
- `providers.ts` 保留为**离线 fallback**（接口失败或加载中时下拉不至于空白）+ `providerMeta` 类型，删除硬编码为唯一数据源的地位。
- 厂商表单（新建/编辑）：code 校验放开为 `^[A-Za-z0-9_-]{1,16}$`（提示文案同步改为「1–16 位字母/数字/短横线/下划线，不限大小写」）；新增「API Key」密码字段（`Input.Password`，**选填**，编辑态恒为空占位——不回显，留空=不改动根 `.env`），与环境变量名字段并排。
- 遵循原型先行：先在 `prototype/pages/` 增补厂商管理页（含 index 导航），React 侧 1:1 还原，浏览器截图对照验收。

**D6 · 种子与迁移**
`schema.sql` 增 `gw_provider`（`CREATE TABLE IF NOT EXISTS`，第 13 张表）；`seed.sql` INSERT 5 条（zhipu/deepseek/siliconflow/openai_compat/mock，adapter 各自对应，mock 的 base_url/env_key 为空）。线上库执行增量 DDL + seed（幂等 INSERT OR IGNORE 语义用 `INSERT ... SELECT WHERE NOT EXISTS` 或直接 IF NOT EXISTS 风格）。无数据迁移。

**D7 · API Key 直写工作区根 `.env` + 免重启生效（用户已确认）**
- **写入**：新增 `RootEnvWriter`（gateway-admin）——路径来自配置项 `llm-gateway.env-file`（`start.sh` 以绝对路径传入 `/Users/shoanjen/Projects/.env`，避免依赖进程 CWD；未配置则禁用写入并返回明确错误）。写入语义：按 `^KEY=` 匹配同名行→原值替换，不存在→文件末尾追加；保留其余行/注释/顺序；`FileLock` + 读-改-写单飞（admin 低频，锁粒度足够）；写前校验变量名 `^[A-Z][A-Z0-9_]*$`（对齐 `<厂商>_API_KEY` 惯例）、值不含换行。**只写工作区根 `.env`，绝不写本项目目录内任何文件**（AGENTS 硬约束）。
- **免重启生效**：`CredentialResolver.resolve(ENV_REF, ...)` 改为——先 `System.getenv`，缺失且配置了 `env-file` 时回退逐行解析根 `.env` 取同名值（进程启动后追加的变量 `System.getenv` 拿不到，这是改解析而非改写入的根本原因）；解析结果短 TTL 缓存（~5s），厂商保存后 `configCache.invalidate()` 即热生效。写入失败（权限/锁超时）→ 保存请求返回错误，厂商记录回滚（不落半成品）。
- **泄密面收敛**：`ProviderController` 接收的 `apiKey` 字段——不映射进 `GwProvider` 实体（单独入参）、不落库、响应序列化不含；`AuditAspect` 对入参 JSON 中 `apiKey` 键做脱敏替换（复用 `SensitiveMasker` 惯例）；日志不打印。
- **约束偏差说明**：工作区 AGENTS 第六节原表述为根 `.env`「只读」——本设计按用户 2026-11-15 明确要求改为「管理面受控写入」（仅管理员 JWT + 审计动作触发）；开发/验收阶段仍不新增任何真实厂商密钥（仅假值），登记规则不变。

**D8 · code 格式（用户已确认放开大小写）**
前端校验 `^[A-Za-z0-9_-]{1,16}$`；后端同步校验（1–16 位、字符集同前）。长度上限 16 = `gw_channel.provider VARCHAR(16)` 列宽，超长会导致渠道无法引用；唯一性由 `uk_provider_code` 承担，`utf8mb4_unicode_ci` 使 `ZHIPU`/`zhipu` 撞键→409（既定行为，规格已注明）。

**D9 · 渠道页折叠/检索/探测反馈行**
- 折叠：卡片头部（状态灯/名称/编码/厂商/凭据/操作按钮）常显，模型表+新增模型入口默认收起；`expanded` 状态按渠道 id 记忆（Map），工具栏提供「全部展开/收起」（作用于当前检索可见集）。
- 检索：客户端实时过滤，匹配域 = code/名称/provider/base_url/模型名（大小写不敏感）；与折叠联动——「全部展开/收起」只影响可见集。
- 探测反馈：原实现将结果 span 内联在头部右侧且 flex 不可收缩，长错误（如 upstream network error 长串）溢出卡片边界压到相邻卡片——改为头部下方独立反馈行（`wordBreak: break-all` + 成功/告警底色与图标），任意长度都不溢出。

## Risks / Trade-offs

- [厂商记录被删后渠道变「未知 provider」] → D4 引用保护在删除前拦截；即便绕过（直接改库），D3 行为是安全失败（不可用而非错路由）。
- [adapter 白名单与注册表漂移] → D4 从 registry 动态取 keys，不维护第二份清单。
- [下拉接口失败导致渠道表单不可用] → D5 硬编码 fallback 保留，仅展示降级。
- [ConfigCache 缓存厂商表后新增厂商需生效] → 与渠道/路由相同：写操作后 `configCache.invalidate()`，数据面下次读取重载。
- [原型 1:1 工作量被低估] → 原型页结构复用 Channels 页表格+Modal 骨架，仅新增清单与表单字段。
- [根 `.env` 被并发写坏/写入半截] → D7 原子写（临时文件 + rename）+ 文件锁；失败即报错且厂商保存回滚。
- [密钥经审计/日志/接口泄漏] → D7 三处收敛（实体不映射、审计入参 `apiKey` 脱敏、不打日志）；编辑态不回显。
- [回退读取根 .env 扩大凭据读取面] → 仅 ENV_REF 模式、仅变量名精确匹配、文件路径由配置显式指定；未配置 `env-file` 时行为与现状完全一致。

## Migration Plan

1. 执行增量 DDL + seed（幂等，可重复执行）→ 旧版本后端不受影响（只增表）。
2. 部署新后端（含 ProviderResolver 链路）→ 种子渠道行为不变；若厂商表被清空则渠道进入待配置（安全失败）。
3. `start.sh` 追加 `--llm-gateway.env-file=<工作区根 .env 绝对路径>` 传参 → 未传时凭据解析行为与现状一致（仅 `System.getenv`），厂商 API Key 写入功能禁用并报明确错误。
4. 部署前端（新页 + 下拉 API 化 + 厂商表单新字段）。
5. 回滚：回退代码即可，表与数据保留无副作用；前端单独回退时下拉走 fallback 仍可用；根 `.env` 中已写入的变量保留（人工可删，不影响回滚）。

## Open Questions

（无——适配器策略已在需求澄清时确认为 D2 的 adapter 字段方案。）
