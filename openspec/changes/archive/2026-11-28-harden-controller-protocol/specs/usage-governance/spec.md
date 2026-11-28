# Spec Delta

## ADDED Requirements

### Requirement: Playground 并发额度全路径释放

Playground 管理面调用 SHALL 在所有终结路径上释放并发额度：非流式成功、非流式失败、流式完成、流式异常、客户端断连——任一情形 MUST NOT 遗留未释放的并发计数（并发限制器为无 TTL 的确定性计数，遗留即永久占用）。

#### Scenario: 非流式成功释放

- **WHEN** Playground 非流式对话成功返回
- **THEN** 该调用的并发额度被释放，后续调用不受占用影响

#### Scenario: 连续调用不触达限额

- **WHEN** 对 Playground 连续发起超过其并发上限次数的非流式成功调用（如上限 10 次则连发 15 次）
- **THEN** 全部调用成功，无「concurrency limit exceeded」拒绝
