# Tasks

## 1. 数据库与种子（gateway-dao）

- [x] 1.1 `schema.sql` 新增第 13 张表 `gw_provider`（id/code UNIQUE/display_name/adapter/base_url/env_key/status/remark/created_at/updated_at），在共享库执行增量 DDL 后用 `SHOW TABLES` 与 `DESCRIBE gw_provider` 验证建表成功
- [x] 1.2 `seed.sql` 幂等回填 5 条厂商（zhipu/deepseek/siliconflow/openai_compat/mock，adapter 各自对应，mock 的 base_url/env_key 为空），重复执行 seed 不产生重复行（按 `SELECT COUNT(*) FROM gw_provider` = 5 验证）

## 2. 后端厂商 API 与解析链路

- [x] 2.1 新增 `GwProvider` 实体 + `GwProviderMapper`，编译通过（`mvn -q -pl gateway-dao compile`）
- [x] 2.2 新增 `ProviderController`（GET/POST/PUT/DELETE `/api/admin/providers`，Result<T> + `@Audited`），实现 code 唯一、adapter 白名单（取自 `LlmUpstreamRegistry.keys()`，需在 registry 新增 keys() 暴露）、删除引用保护（存在引用该 code 的渠道则拒绝）；单测覆盖 4 个 spec Scenario（列表/创建/重复拒绝/非法 adapter/引用保护）通过
- [x] 2.3 新增 `ProviderResolver`（厂商记录→adapter→registry，`ConfigCache` 启动批量加载厂商表并随 invalidate 重载），单测覆盖「新增厂商 adapter 解析成功」与「未知 provider 返回 empty」
- [x] 2.4 改造 4 处解析点走 `ProviderResolver`：`ConfigCache:129` 启动校验、`FailoverEngine:332` 选路、`ChannelController` 探活与 `effectiveStatus`（未知 provider → 探测「未知厂商」/状态 2）；`mvn test` 全绿（含既有 92 例不回归）

## 3. 原型（prototype/ 先行）

- [x] 3.1 `prototype/pages/` 新增厂商管理页（复用 Channels 页表格+Modal 骨架：列表/新建/编辑/删除/启停，暗色主题令牌与动画一致），并在 `prototype/index.html` 导航「渠道与模型」后插入「厂商管理」入口；浏览器打开原型页截图确认导航可达、表单完整

## 4. React 控制台（web/）

- [x] 4.1 新增 `pages/Providers.tsx` + 路由 `/providers` + `Shell.tsx` 菜单项（插在「渠道与模型」后，titleMap/zhMap 补条目）；`pnpm build` 通过
- [x] 4.2 `Channels.tsx` 表单「上游厂商」下拉改读 `GET /providers`（仅 status=1，文案「显示名 code」），占位联动读所选厂商 base_url/env_key；`providers.ts` 降级为离线 fallback；接口失败时下拉仍展示 fallback 清单（断网/500 场景手测）
- [x] 4.3 浏览器逐项验收：菜单入口可达 → 页面新建一家厂商（如月之暗面，adapter=openai_compat）→ 新增渠道下拉出现该厂商且占位联动 → 删除被引用厂商返回冲突提示；截图对照原型 1:1

## 5. 集成与回归

- [x] 5.1 真实链路：`bash scripts/start.sh` 启动，新建厂商→建渠道（ENV_REF）→探测在线→Playground 经路由调用成功；未知 provider 渠道探测返回「未知厂商」且路由不选中
- [x] 5.2 全量回归：`mvn test` + `cd web && pnpm build` + 既有 e2e/压测脚本抽查（不新增端口 8215/5209 不变），结果记录进变更目录

## 6. 增量修订：code 放开大小写 + API Key 直写根 .env（2026-11-15）

- [x] 6.1 后端：`RootEnvWriter`（`llm-gateway.env-file` 配置 + 原子写/文件锁/变量名校验）；`ProviderController` 新增选填 `apiKey` 入参（不映射实体、不回显、保存后写根 .env、失败回滚）；`CredentialResolver` ENV_REF 缺失时回退解析根 .env（短 TTL 缓存，配合 invalidate 热生效）；`AuditAspect` 入参 `apiKey` 脱敏；`start.sh` 传入 env-file 绝对路径；`mvn -q compile` 通过
- [x] 6.2 后端单测：`.env` 追加/覆盖/留空不动/非法变量名拒绝、回退读取命中（getenv 缺失→.env 命中、均缺失→原 UNCONFIGURED）、审计入参无密钥明文、code 格式 1–16 位含大写通过/超长与非法字符 400——`mvn test` 全绿（含既有 204 例不回归）
- [x] 6.3 前端与原型：`Providers.tsx` code 校验改 `^[A-Za-z0-9_-]{1,16}$`（提示文案同步），表单新增「API Key」密码选填字段（编辑态空占位不回显）；`prototype/pages/providers.html` 同步新字段与文案——`pnpm build` 通过，截图对照原型
- [x] 6.4 浏览器验收 + 回归：新建厂商填大写 code（如 `MoonShot-V2`）+ 假密钥保存 → 根 `.env` 出现对应行（其余行不变）→ 该厂商渠道 ENV_REF 探测免重启解引用成功 → 重新打开编辑表单/列表接口/审计日志三处均无密钥明文 → code 超 16 位被拒 → `mvn test` + `pnpm build` 回归，结果追加记录进 verification.md（假密钥按工作区 AGENTS 第六节脱敏登记，不留真实 key）

## 7. 增量修订：渠道表单自动带出凭据引用/base_url（2026-11-15）

- [x] 7.1 `Channels.tsx`：选择/切换厂商自动填充 base_url 与凭据引用（智能规则：空或等于上一厂商默认值时刷新，自定义保留）；新建表单按默认厂商预填充；编辑打开时空凭据引用回填厂商 envKey；ENV_REF 提示「密钥已存于根 .env，无需填明文」——`pnpm build` 通过
- [x] 7.2 浏览器验收 + 回归：新建选厂商字段带出（非占位）→ 切换厂商自定义值保留 → 编辑空凭据引用回填 → 提示文案正确；`mvn test` + `pnpm build` 全绿，结果追加 verification.md

## 8. 增量修订：渠道页折叠/检索/探测反馈（2026-11-15）

- [x] 8.1 `Channels.tsx`：卡片默认折叠（头部常显操作、展开显示模型表）+ 全部展开/收起；工具栏关键字检索（code/名称/厂商/base_url/模型名，实时过滤、空态）；探测结果改独立反馈行（`wordBreak: break-all`，修复与相邻卡片重叠）——`pnpm build` 通过
- [x] 8.2 浏览器验收 + 回归：默认折叠 → 展开显示模型 → 全部展开/收起 → 关键字过滤与空态 → 探测长错误独立行不重叠；`mvn test` + `pnpm build` 全绿，结果追加 verification.md

## Workflow follow-up

- 评审通过后归档变更（`openspec-archive-change`），确认 `openspec/specs/provider-management/spec.md` 生成。
