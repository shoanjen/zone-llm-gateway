# Verification · refactor-ddd-boot-alignment

> 验收时间：2026-11-22 · 基线：重构前 92 单测 + 7 集成 + e2e + 压测 8,880 流零丢帧

## 一、测试基线（7.1）

| 模块 | 测试数 | 结果 | 说明 |
|---|---|---|---|
| zone-llm-gateway-common | 19 | ✅ | util（AesGcm/ApiKeyManager/SensitiveMasker/TraceIds）+ 契约 shim + JwtService |
| zone-llm-gateway-domain | 36 | ✅ | 实体规则 17 + RouteBindingResolver 10 + RouteSelector 6 + MeterWindow 3 |
| zone-llm-gateway-infrastructure | 56 | ✅ | 上游/凭据/注册表/env 写入 + 限流/配额/拉黑/健康/计量聚合/告警/快照 |
| zone-llm-gateway-service | 40 | ✅ | 鉴权 3 + 容灾引擎 5 + 管道 5 + 路由 5 + 应用密钥 14 + 厂商 8 |
| zone-llm-gateway-web | 4 | ✅ | 审计脱敏（apiKey 掩码/envKey 保留/无键不扰） |
| zone-llm-gateway-bootstrap | 6 | ✅ | ArchUnit 六条分层守护 |
| **集成** | **9** | ✅ | 容灾切换/401 防枚举/models/SSE 帧/配额恢复/QPM/日志落库/路由绑定三层解析×2（独立库 + Redis db5 + mock 渠道） |
| **合计** | **170** | **全绿** | `mvn clean test` BUILD SUCCESS |

断言语义与旧 92+7 基线一一对应；新增覆盖：领域实体规则、仓储实现行为（降级/恢复/阈值）、管道治理顺序与成本快照。

## 二、规格逐项验收（7.4 · specs/admin-api-contract 六条 Requirement）

| Requirement | 验收方式 | 结果 |
|---|---|---|
| 管理面统一返回体 | 真机 curl：登录成功 `{success:true, code:SUCCESS, message:成功, data:{token…}}`；外壳四字段与前端 `Result<T>` 解包兼容 | ✅ |
| 错误码体系 | 错误凭据 → `BIZ-4002` + 可读文案；`docs/错误码登记.md` 落地（内置复用 + BIZ-7xxx 自定义段） | ✅ |
| 错误类别语义保持 | 别名重复 → `BIZ-4005`（conflict 类）；路由不存在 → `BIZ-7001`（route_not_found 类，route-app-binding spec 断言语义不变）；归属人已设 → `BIZ-4005`（key-owner-identity spec「冲突错误」语义不变） | ✅ |
| Zone-Trace-Id 关联 | 管理面响应头 `Zone-Trace-Id: t-20261122…` 存在；ZoneLog 日志含 traceId | ✅ |
| 管理面接口文档 | dev 配置 Knife4j（basic 认证、口令非默认值）；prod `springdoc.api-docs.enabled=false` | ✅（配置面） |
| 契约面隔离 | 数据面无密钥 → OpenAI 兼容错误体 `{"error":{message,type,code,trace_id}}` **非 ZoneResult 外壳**；SSE 帧格式 `data: …\n\n` + `[DONE]` 逐字节一致；增量头仅 Zone-Trace-Id | ✅ |

## 三、真机全链路（7.2）

签发（ZoneResult 外壳 + 明文仅一次 + owner 落库）→ `/v1/models`（启用别名清单）→ `/v1/chat/completions`（zhipu 真实上游，OpenAI 结构 + usage）→ `gw_request_log` 落库（trace_id/alias/tokens/route_source=APP）→ 审计切面（delete_key 落 `gw_audit_log`）。启动三关键字（zone-datasource/zone-redis/zone-log）+ Flyway baseline（存量库只标记不执行 DDL）✓。

## 四、压测复测（7.3 · NFR-01/02）

| 指标 | 基线（2026-11-14） | 本次（重构后） | 判定 |
|---|---|---|---|
| 完成流（含 [DONE]） | 8,880 | **9,200** | ✅ 超基线 |
| 丢帧率 | 0.00% | **0.00%** | ✅ |
| TTFT（网关附加延迟）p99 | ≈32ms | **27ms**（p95=21ms） | ✅ ≤30ms 阈值 |
| 整流耗时 p99 | ≈443ms | 447ms | ✅ 持平 |
| 断连取消 | 生效 | 生效（k6 aborter 1,560 / Node 10） | ✅ |
| 并发 | 200 VU | 220 VU（k6 checks 100%：55,656/55,656） | ✅ |

双工具交叉验证一致（k6 + Node 逐帧计时）。压测遗留数据（bench 渠道/路由/密钥/应用）已清理。

## 四·补、原型逐页截图走查（用户固定验收项，2026-11-22 补）

React 控制台 10 页 vs prototype/pages/*.html 逐页真实渲染对照（1440×900，IAB 浏览器）：

| 页面 | 对照结果 |
|---|---|
| login | ✅ 深色玻璃分屏 + 品牌叙事 + 渐变主按钮，与原型逐项一致 |
| dashboard | ✅ 四 stat 卡（真实数据）+ 7 日趋势 + 渠道健康状态灯 |
| apps | ✅ 卡片渐进披露 + 签发入口 + 默认路由徽章 + keyCount 分页 |
| routes | ✅ 名称主标识/alias mono 次级 + 引用计数 + 整链候选（DEGRADED 标记） |
| channels | ✅ 折叠卡头部常显操作 + 在线/待配置状态灯 + env 凭据引用 |
| providers | ✅ 表格 + adapter 白名单数据源提示 |
| logs | ✅ 多维过滤 + 141,211 条真实落库 + 499 断连/200 状态徽章 + estimated* 标记 |
| stats | ✅ token 趋势 + 模型分布环图 + 区间成本 + CSV 导出（首截为截图旧帧伪象，重截排除） |
| alerts | ✅ 通知中心（真实告警落库）+ 审计 before/after diff 着色 |
| playground | ✅ **流式对话真实回复**（zhipu-01 · TTFT 784ms · tokens 25 meta 回填）+ 滑杆/空态一致 |

**走查发现并修复**：审计 after 快照泄漏签发明文——`plaintext` 字段（key-owner-identity 引入）不在 `AuditAspect.maskApiKey` 脱敏清单（旧版即存在，非重构回归）。修复：正则覆盖 `(?:apiKey|plaintext)` + 新增断言；修复后全量回归 **170 测试全绿**（2026-11-23 复核）。

## 五、已知环境注意事项（不阻塞验收）

1. **集成测试须禁用虚拟线程**（测试属性 `spring.threads.virtual.enabled=false`）：surefire 环境下 Hikari 惰性建连与虚拟线程组合会挂起；生产 dev/prod 保持虚拟线程开启（真机 200+ SSE 长连接压测通过）。
2. 压测限流语义澄清：`qpm_limit=0` = 使用默认 60（非不限，旧版同款语义）；压测应用须设超大限值。
3. ZoneResult 成功码为 `SUCCESS`（旧 `ok`），前端仅以 `success` 判定，解包兼容（spec 已注明）。
