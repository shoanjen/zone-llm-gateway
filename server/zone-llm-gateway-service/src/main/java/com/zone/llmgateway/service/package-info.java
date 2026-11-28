/**
 * DDD 应用层（用例编排）——包结构对齐 zone-boot-template：
 * {@code service} 应用服务接口、{@code service.impl} 应用服务实现、{@code manager} 通用业务组件、
 * {@code converter} 实体→Res 转换器、{@code request}/{@code response} 接口契约。
 * 规则：只依赖 domain 接口（ArchUnit 守护）；出参一律 Res，domain 实体不越过应用层；
 * 数据面 /v1 OpenAI 协议负载（JSONObject）与管道内部记录属协议域，为本项目有意豁免。
 */
package com.zone.llmgateway.service;
