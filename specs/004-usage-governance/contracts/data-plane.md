# Contract Delta: 数据面 `/v1/**`（批 3a）

**基线承诺**（spec data-plane R1 / OpenAI 生态豁免）：请求/响应结构零变化；本批仅**新增拒绝语义**，全部走既有 OpenAI 错误体 `{error:{message,type,code}}` 与批 0 的真实状态码工程（流式首帧前按状态码返回）。

## 1. 治理判定链（新增两闸，顺序固定）

```
认证(Bearer sk-llm-…) → 应用闸(既有 QPM/并发/日月 token 配额)
  → [新] 密钥闸: qpm_limit / concurrency_limit / daily_token_quota   （未设=直通）
  → [新] 预算硬停闸: 项目预算 → 团队预算                              （未设/未开=直通）
  → 路由解析/容灾 → 上游
```

- 两道闸独立判定，以更严者拒；拒绝即早退，走 `recordFailure` 失败访问行（apiKeyId/alias 已带，统计入行遵守 `_unknown` 归一）。

## 2. 错误语义

| 场景 | HTTP | OpenAI type | code(自定义) | message 样例 |
|---|---|---|---|---|
| 密钥 QPM/并发超限 | 429 | `rate_limit_error` | `rate_limit_exceeded` | `key "ci-bot" qpm limit exceeded: 10/min` |
| 密钥日 token 超限 | 403 | `permission_error` | `quota_exceeded` | `key "ci-bot" daily token quota used=102000 limit=100000 (resets 00:00 +08:00, lag ≤1min)` |
| 项目预算硬停 | 403 | `permission_error` | **`budget_exceeded`** | `app "proj-a" monthly budget exceeded: ¥108.20/¥100.00` |
| 团队预算硬停 | 403 | `permission_error` | **`budget_exceeded`** | `team "infra" monthly budget exceeded: ¥980.00/¥900.00 (via app "proj-a")` |

- 流式请求命中任一闸：**首帧前按真实状态码 + JSON 错误体**（批 0 语义延续，不再 200 空响应）。
- 响应头零变化（成功流仍 `X-Gw-Trace-Id`）。SDK 兼容性：`type` 均为 OpenAI 既有枚举，调用方按 type/status 分类的重试策略不被破坏；`budget_exceeded` 属不可重试（权限类），限额属可退避重试——由 type 区分（rate_limit_error vs permission_error）。

## 3. 判定滞后口径（对外文档明示）

- QPM/并发：即时（Redis 原子窗口）。
- 密钥日 token / 预算：微批 flush + ≤60s 缓存，**≤1 分钟滞后**——越界后最多 1 分钟窗口内仍放行（软闸语义，spec SC-004 定义）。
- 预算缓存失效路径：`budgets/save` 主动清对应键（提高预算/关硬停最快下一请求即恢复，远优于 5 分钟上限）。

## 4. 非变化清单（回归红线）

- 有效请求且未触新闸：响应逐字节不变（SC-006 基线=e2e 十步原样通过）。
- 未设密钥限额 + 未设预算的部署：零新 Redis 键、零新 SQL 查询进入热路径（闸为条件短路，配置列 NULL 即跳过）。
- Playground 走同一治理链（虚拟项目即普通项目，spec 假设）；其非流式/流式 meta 出参补 `budgetStatus` 字段仅管理面可见，数据面零变化。
