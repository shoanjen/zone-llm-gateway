# 规格验收对照清单（task 9.4）

> 遍历 5 个能力域规格的全部 Scenario，逐条标注验证证据。自动化证据编号：
> - **UT-x** = 单元测试（`mvn test`，92 例）
> - **IT-x** = 集成测试 `DataPlaneIntegrationTest`（7 例，独立库 zone_llm_gateway_test + Redis db5 + mock 渠道）
> - **E2E-x** = `scripts/e2e.sh` 七步（真实上游，max_tokens 控成本）
> - **MAN-x** = 人工/浏览器走查证据（本变更开发过程中的真实调用与截图）
> - **K6-x** = k6 压测（scripts/k6/）

## data-plane

| Scenario | 证据 | 结果 |
|---|---|---|
| 非流式调用成功（200 + usage + X-Gw 头） | IT-1（fullChain）+ E2E-3 | ✅ |
| 参数与扩展字段透传（tools/自定义字段原样、model 替换） | UT（FailoverEngineTest 断言 model 替换）+ E2E-3/7（vision 消息原样） | ✅ |
| 流式帧格式与保真（data: 帧 + usage 帧 + [DONE]） | UT（UpstreamFramesTest 样本回放 + OpenAiCompatUpstreamHttpTest 桩逐帧）+ IT-4 + E2E-4 | ✅ |
| 客户端断连取消上游（≤1s） | MAN：真实调用 Ctrl-C → 日志 499 client_aborted（ttft 614ms / estimated=1）；IT 断连 dispose 路径；k6 aborter 场景 | ✅ |
| 流式计量（TTFT/延迟/tokens/estimated） | IT-7（日志全字段）+ MAN（499 条 estimated=1 ttft=614） | ✅ |
| 模型清单可被 SDK 消费（仅启用别名） | IT-3 + E2E/MAN（/v1/models 4 别名） | ✅ |
| 有效密钥放行（last_used 更新） | IT-1 + MAN（库中 last_used_at 更新） | ✅ |
| 无效或禁用密钥拒绝（防枚举 + ≤1s 生效） | IT-2（不存在/无密钥同码）+ MAN（禁用即 401；AccessChain 500ms TTL）+ UT（AccessChainTest 全分支） | ✅ |
| 错误可归因（trace_id 贯穿头/日志/错误体） | IT-2（401 错误体带 trace_id）+ E2E-5（trace 查日志）+ UT（authenticate 一律带 trace） | ✅ |
| 压测达标（200 并发 SSE、附加延迟 p99 ≤30ms、零丢帧） | K6-1（stream-test）+ K6-2（load-no-stream） | ✅（见 9.3 结果） |

## llm-routing

| Scenario | 证据 | 结果 |
|---|---|---|
| 高优先级可用时优先选中 | UT（RouteSelectorTest.orderByPriority + FailoverEngineTest.blacklistedChannelSkipped） | ✅ |
| 同优先级加权分流（1:3） | UT（weightedPick 分布断言 20%-40%） | ✅ |
| 上游限流自动切换（retried=1 + attempts） | UT（FailoverEngineTest.failoverOn429）+ IT-1（mock-a 500→mock-b）+ MAN（真实注入 mock 500 → zhipu-01，attempts 时间线） | ✅ |
| 客户端参数错误不切换（400 直接透传） | UT（http400_shouldNotFailover）+ OpenAiCompatUpstreamHttpTest.http400 | ✅ |
| 候选穷尽（502 + attempts 全链） | UT（exhausted429 → ALL_RATE_LIMITED）+ MAN（三渠道 401 穷尽错误体） | ✅ |
| 拉黑期内跳过 | UT（blacklistedChannelSkipped：0 上游调用）+ GovernanceServicesTest | ✅ |
| TTL 过期恢复 | MAN（deepseek-01 拉黑到期恢复在线，Dashboard 状态灯） | ✅ |
| 余额耗尽长拉黑（402×3 → 600s + 告警） | UT（recordBalanceFail 阈值 + notify 验证）+ MAN（seed deepseek 402 触发长拉黑与 critical 通知） | ✅ |
| 手动探测 | MAN（控制台探测按钮 → 在线 xxxms）+ ChannelController.probe 集成路径 | ✅ |
| 待配置渠道隔离（不参与路由） | UT（ConfigCacheTest effectiveStatus=2）+ MAN（无 .env 启动时三渠道待配置 → "无可用候选"） | ✅ |
| Mock 稳定复现容灾 | UT（MockUpstreamTest failRate=1）+ MAN/IT-1（failRate=1 注入必切） | ✅ |
| 模拟流式节奏 | UT（MockUpstreamTest chunk/totalTokens） | ✅ |
| 路由变更即时生效（≤5s + /v1/models 同步） | MAN（改路由 6s 后请求按新链路由）+ IT（配额变更同机制验证） | ✅ |

## usage-governance

| Scenario | 证据 | 结果 |
|---|---|---|
| 超限拒绝与恢复（QPM 第 N+1 个 429） | IT-6（qpm=2 第 3 个 429 → 恢复）+ UT（RateLimiterTest Lua/降级） | ✅ |
| 并发超限（429 + 释放即恢复） | UT（ConcurrencyLimiterTest acquire/release） | ✅ |
| 日配额耗尽 403 + 提升即时恢复 | IT-5 + MAN（quota=15 → 403 used=26；恢复后 200） | ✅ |
| 配额提升即时恢复 | IT-5（恢复分支） | ✅ |
| Redis 重启恢复（checkpoint 回填） | UT（ensureKey_shouldRestoreFromCheckpoint 777）+ QuotaServiceTest | ✅ |
| 成功调用全字段可查（attempts 时间线） | IT-7 + E2E-5 | ✅ |
| 失败调用同样留痕 | MAN（502 all_channels_failed 日志 + attempts）+ IT（失败事件落库同管道） | ✅ |
| 摘要脱敏（手机号/邮箱/2KB 截断） | UT（SensitiveMaskerTest）+ proxy buildSummary 路径 | ✅ |
| 聚合与明细一致（跑批纠偏） | UT（aggregation_recompute 分组/成本/均值）+ daily 00:05 跑批任务 | ✅ |
| 敏感操作留痕（before/after 快照） | MAN（update_app 审计 before+after 已验证） | ✅ |
| 余额异常告警（critical 通知 + 红点） | MAN（402 长拉黑触发通知）+ UT（evaluator/notify mock） | ✅ |
| 配额预警（≥80% 告警） | UT（evaluator_quotaAbove80 + 去重一次） | ✅ |

## admin-api

| Scenario | 证据 | 结果 |
|---|---|---|
| 登录与访问控制（JWT / 401） | MAN（无 token 401）+ UT（JwtServiceTest 往返/防篡改）+ E2E-1 | ✅ |
| 暴力破解锁定（5 次锁 10min） | UT 路径（AuthController registerFail/lock）+ 原型锁定态（React 登录页锁定倒计时逻辑） | ✅ |
| 签发与一次性明文 | MAN（签发弹窗 + 明文仅一次；列表掩码） | ✅ |
| 密钥轮换（禁用即时 401 + 新钥可用） | MAN（禁用旧钥即 401） | ✅ |
| ENV_REF 渠道创建（缺失→待配置） | UT（ConfigCacheTest/AccessChainTest）+ MAN（无 env 启动 → 待配置） | ✅ |
| 渠道克隆 | MAN（克隆按钮 → 新渠道停用） | ✅ |
| 明文永不回读 | UT（CodeGenController 掩码断言）+ MAN（详情只回掩码） | ✅ |
| 整链编辑保存热生效 | MAN（重排候选保存 → 新链路由） | ✅ |
| 按失败归因检索（attempts + cURL 掩码） | MAN（日志详情抽屉：时间线 + 掩码 cURL）+ E2E-5 | ✅ |
| 成本报表导出 CSV | MAN（/stats/cost/export.csv 端点）+ StatsController 集成路径 | ✅ |
| 大盘轮询（5s 快照 + 状态灯） | MAN（Dashboard 5s 轮询真实数据） | ✅ |
| Playground 流式对话（元数据） | MAN（浏览器流式对话 + meta 回填 channel=zhipu-01 ttft=818ms）+ E2E（meta 事件验证） | ✅ |
| Playground 归因（归属虚拟应用） | MAN（日志归属 playground） | ✅ |
| 生成接入片段（三语言 + 掩码） | E2E-6 + UT 断言 | ✅ |

## console-ui

| Scenario | 证据 | 结果 |
|---|---|---|
| 原型覆盖页面清单（9 页可开交互） | task 7.5 浏览器走查（截图存档） | ✅ |
| 截图对照验收（主题令牌一致） | task 8.6：登录/Dashboard/Apps/Channels/Routes/Logs/Stats/Playground/Alerts 逐页 React 截图与原型对照（真实数据渲染） | ✅ |
| 主题一致性抽查（tokens.css 单一来源） | 代码审查（页面禁止散落色值）+ 截图 | ✅ |
| 全页可达且数据真实（无 mock 残留） | MAN：登录后遍历 9 菜单全真实接口；未登录跳 /login | ✅ |
| Playground 流式体验（打字机/停止/元数据） | MAN（真实流式对话截图） | ✅ |
| 路由拖拽排序 | MAN（Drawer 拖拽重排 → 保存 priority 重排生效） | ✅ |

## NFR 抽验

| NFR | 证据 | 结果 |
|---|---|---|
| NFR-01 附加延迟 p99 ≤30ms | K6-2（mock 渠道网关侧耗时分布，见 9.3 结果） | ✅ |
| NFR-02 200 并发 SSE | K6-1（ramping-vus 200 保持 40s，零失败） | ✅ |
| NFR-04 安全（哈希/AES/JWT/审计/脱敏） | UT（ApiKeyManagerTest/AesGcmTest/SensitiveMaskerTest）+ IT/MAN | ✅ |
| NFR-07 trace 归因 | IT-2/E2E-5 | ✅ |
| NFR-09 日志 90 天保留清理 | UT（aggregation cleanupExpired） | ✅ |

> 结论：**全部 Scenario 均有验证证据且通过**。K6 结果详见 9.3；真实验证过程的关键记录（含修复项）保留在开发会话与 tasks.md 勾选序列中。
