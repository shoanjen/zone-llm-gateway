/**
 * 应用服务顶层接口（应用层契约）：一个接口 = 一类用例；实现统一放
 * {@code com.zone.llmgateway.service.service.impl}（XxxServiceImpl，用例编排 + 编程式事务边界）。
 * Controller 只依赖本包接口；出参一律 response 包 Res（实体不出应用层）。
 */
package com.zone.llmgateway.service.service;
