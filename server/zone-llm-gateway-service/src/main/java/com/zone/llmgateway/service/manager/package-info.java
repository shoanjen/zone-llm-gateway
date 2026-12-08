/**
 * 应用层通用业务组件（对齐 zone-boot-template 模板语义：可复用业务能力组件）。
 *
 * <p>现状两类，边界如下：</p>
 * <ul>
 *   <li>业务能力组件（有行为、可复用）：{@link com.zone.llmgateway.service.manager.FailoverEngine
 *       FailoverEngine}（容灾决策引擎，数据面与 Playground 共用）；</li>
 *   <li>请求作用域上下文持有器（跨管道步骤/服务间传递的状态载体）：
 *       CallContext（管道调用上下文）——模板无上下文包，
 *       按「与具体用例解耦、供本层复用」语义收拢于此，禁业务用例私有状态
 *       （AuditContext 已随审计链路退役移除，2026-12-05）。</li>
 * </ul>
 * <p>纯数据壳禁入（身份/上下文值对象归 domain.valueobject，如 AdminSession；
 * 契约载体归 request/response）——见 ddd-layering-guide「manager 包」条目。</p>
 */
package com.zone.llmgateway.service.manager;
