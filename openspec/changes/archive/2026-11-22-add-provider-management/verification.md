# Verification · add-provider-management（2026-11-15）

## 1. 单元/集成测试（task 5.2）

- `mvn test`：**204 个测试，0 失败 0 错误**（含 build-llm-gateway 既有 92 例不回归）
- 新增用例：
  - `ProviderControllerTest`（7 例）：列表/创建/重复 code 409/非法 adapter 400/引用保护 409/无引用删除/更新校验
  - `ProviderResolverTest`（3 例）：新增厂商经 adapter 分发/未知厂商 empty/adapter 未注册安全失败
  - 既有 `AlertAndConfigTest`、`FailoverEngineTest`、`DataPlaneIntegrationTest` 已适配新解析链路（集成测试补种 `gw_provider`）
- `cd web && pnpm build`：✅ 通过（2.9s）

## 2. 真实链路 e2e（task 5.1）

- `bash scripts/e2e.sh`：**7 步全部通过**——真实 zhipu glm-4-flash 非流式/流式（usage 帧+[DONE]）/trace 归因/代码片段/视觉抽查，流量经新 ProviderResolver 链路（渠道 → gw_provider 记录 → adapter → 注册表）
- 管理面 API 冒烟：
  - `POST /providers` 创建 moonshot（adapter=openai_compat）→ 成功
  - 重复 code → `409 conflict`；非法 adapter → `400 bad_request`
  - 新厂商建渠道（ENV_REF）→ 探测走 adapter 分发，凭据缺失时 reason 正确、effectiveStatus=2
  - `DELETE /providers/{id}` 被渠道引用 → `409 conflict`
  - 未知 provider 渠道（直插 DB `ghostprov`）→ 探测 `未知厂商: ghostprov`、状态 2（安全失败，不兜底）

## 3. 浏览器验收（task 4.3）

- 菜单「渠道与模型」后新增「厂商管理」→ 点击直达 `/providers`
- 页面 UI 新建 OpenRouter（adapter=openai_compat）→ 列表即时出现
- 新建渠道表单「上游厂商」下拉读取 `GET /providers`（7 项，含新建厂商；仅启用项）
- 选择「月之暗面 moonshot」→ base_url 占位 `https://api.moonshot.cn/v1`、凭据占位 `MOONSHOT_API_KEY`（联动生效）
- 删除被引用的 moonshot → 确认框 → 错误提示 + 行保留（引用保护生效）
- 截图对照 `prototype/pages/providers.html`：页面结构/表格列/弹窗字段/暗色主题/动画一致 ✅

## 4. 压测抽查（task 5.2）

- `node scripts/k6/load-node.mjs`（200 并发 SSE，30s + 断连取消专项）：
  - 完成流 8845（含 [DONE] 8844），断连取消 10，reqErr 4（并发断连抖动，非丢帧）
  - TTFT p50=11ms / p95=22ms / p99=31ms；整流 p95=458ms
- 端口不变：server **8215** / web **5209**（无新增监听）

## 5. 数据库

- `zone_llm_gateway` 第 13 张表 `gw_provider` 建成（`SHOW TABLES` / `DESCRIBE` 验证）
- `seed.sql` 幂等回填 5 家内置厂商（重复执行 `COUNT(*)=5`）
- 验收遗留数据（可留作演示，可随时删除）：厂商 `moonshot`(id=6)、`openrouter`(id=7)，渠道 `moonshot-01`(id=8，待配置态)


## 6. 增量修订验收（2026-11-15，第 6 组任务）

### 6.1/6.2 后端与单测
- `mvn test`：**126 测试 0 失败 0 错误**（原 102 + 新增 24：`CredentialResolverEnvFileTest` 6、`RootEnvWriterTest` 7、`AuditApiKeyMaskTest` 3、`ProviderControllerTest` 14 含 4 个新增 code/apiKey 场景与 1 个空 SET 回归）
- 验收中发现并修复 1 个真实缺陷：仅提交 `apiKey` 的 PUT → patch 全 null → MyBatis-Plus 生成 `UPDATE gw_provider SET WHERE id=?` 空子句 SQL 错误（`internal_error`）→ update 改为用 old 值填充未提供字段（部分更新语义 + SET 恒非空），已补 `update_onlyApiKey_shouldKeepOldFieldsAndNotProduceEmptySet` 回归用例

### 6.3 前端与原型
- `Providers.tsx`：code 校验 `^[A-Za-z0-9_-]{1,16}$` + 提示「1–16 位字母/数字/短横线/下划线（不限大小写）」；表单新增「API Key」密码字段（选填、mock 禁用、编辑态空占位）
- `prototype/pages/providers.html` 同步新字段与文案；`pnpm build` 通过

### 6.4 浏览器验收（API 层 + 浏览器层）
| 场景 | 结果 |
|---|---|
| 大写 code `MoonShot-V2` 创建 | ✅ 成功入库并展示 |
| code 超 16 位 / 含空格 | ✅ 400 bad_request |
| code 大小写不敏感重复（`moonshot-v2`） | ✅ 409 conflict（ci 排序规则） |
| apiKey+envKey 创建 → 根 `.env` 写入 | ✅ 第 65 行出现 `MOONSHOT_V2_API_KEY=…`，diff 确认仅 +1 行、64 行原内容零改动、权限保持 600 |
| **免重启生效**：新厂商建渠道 ENV_REF → 探测 | ✅ reason 为「上游 DNS 解析失败」而非「环境变量不存在」——凭据已解引用、请求已发出（仅测试域名不可达） |
| 编辑留空 apiKey → `.env` 不变 | ✅ shasum 前后一致 |
| 编辑带新 apiKey → 同名变量覆盖 | ✅ 值替换、无重复行、总行数不变 |
| apiKey 无 envKey | ✅ 400「必须提供环境变量名」 |
| 列表接口无 apiKey/明文 | ✅ 响应原文无 `apiKey` 键、无假密钥串 |
| 编辑表单不回显 | ✅ 密码框 value=""，占位「留空保持现有密钥不变」 |
| 审计日志无明文 | ✅ `/audit` 50 条无假密钥串、无 `apiKey` 键（`AuditAspect.maskApiKey` 兜底） |
| 新建表单截图对照原型 | ✅ code 新提示 + API Key 字段（占位「如 sk-…（选填）」+ hint「保存后自动写入工作区根 .env」） |

- 回归：`mvn test` 126 全绿 + `pnpm build` 通过；端口 8215/5209 不变
- 根 `.env` 备份：`/Users/shoanjen/Projects/.env.bak-20261115`（验收前 64 行原样，可随时比对/清理）
- 验收遗留数据（可整组删除）：厂商 `MoonShot-V2`、渠道 `mshot-v2-01`、根 `.env` 行 `MOONSHOT_V2_API_KEY`（假值）——已按工作区 AGENTS 第六节脱敏登记（`sk-rotat…1000`，标注验收假值）


## 7. 增量修订验收（2026-11-15，第 7 组任务：渠道表单自动带出）

| 场景 | 结果 |
|---|---|
| 新建渠道打开即预填充默认厂商（zhipu）base_url/凭据引用 | ✅ 输入框实际值为 `https://open.bigmodel.cn/api/paas/v4` / `ZHIPU_API_KEY`（非灰色占位） |
| 切换厂商（zhipu→moonshot）字段随新厂商刷新 | ✅ 凭据引用变为 `MOONSHOT_API_KEY` |
| 自定义 base_url 后切换厂商 | ✅ 自定义值 `https://custom.example.com/v9` 保留（智能填充规则） |
| ENV_REF 提示无需填写明文 | ✅ 「密钥已存于根 .env 的 MOONSHOT_API_KEY（厂商管理写入/维护），此处无需填写明文」 |
| base_url 提示已带出 | ✅ 「已带出厂商默认地址，可按需修改」 |
| 编辑凭据引用为空的 ENV_REF 渠道回填 | ✅ `blank-ref-01`（credentialRef=null）打开编辑自动回填 `MOONSHOT_API_KEY`（验收后该测试渠道已删除） |

- 回归：`mvn test` 全绿（后端无改动）+ `pnpm build` 通过
- 说明：自动填充属交互行为，静态原型不适用（design D5 已注明）；spec「渠道表单厂商下拉数据源」需求同步升级为字段自动填充语义


## 8. 增量修订验收（2026-11-15，第 8 组任务：渠道页折叠/检索/探测反馈）

| 场景 | 结果 |
|---|---|
| 默认折叠 | ✅ 7 张卡片全部仅显示头部+操作条，模型表 0 个渲染 |
| 单卡片展开 | ✅ 点击 chevron 展开该卡片模型表（1/7） |
| 全部展开/收起 | ✅ 一键 7/7 展开，按钮切换为「全部收起」 |
| 关键字检索 | ✅ 输入 `glm` 实时过滤仅剩 zhipu-01（模型名命中） |
| 无匹配空态 | ✅ 显示「无匹配渠道（关键字：zzz-not-exist）」 |
| **探测错误独立行不重叠** | ✅ mshot-v2-01（DNS 不可达）探测后错误以红底独立行展示：完整文本「离线 upstream network error: Failed to resolve 'api.example.com' [A(1), AAAA(28)] after 4 queries」自动换行（rowHeight=48px 两行、`wordBreak: break-all`），几何检测 rowRight(735) ≤ cardRight(736) **无溢出/无重叠**；2.5s 后自动消失（原有时序） |

- 根因与修复：原探测结果 span 内联在卡片头部右侧（flex 不可收缩），长错误文本溢出卡片边界压到相邻卡片——改为头部下方独立反馈行（`wordBreak: break-all` + 成功/告警底色与图标）
- 回归：`mvn test` 全绿（后端零改动）+ `pnpm build` 通过
- 新 capability：`channel-console`（spec delta `specs/channel-console/spec.md`，3 个 Requirement / 7 个 Scenario）
