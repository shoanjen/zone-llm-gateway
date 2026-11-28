/**
 * 外部网关实现：上游 LLM（WebClient SSE 流式）/渠道健康探测（WebClient）/凭据解析。
 * 说明：对模板「出站走 ZoneHttpTemplate」为本项目有意差异——数据面必须 SSE 流式透传，
 * 健康探测与上游调用共用 reactor WebClient 基线；非流式简单调用可按需切换二方包 ZoneHttpTemplate。
 */
package com.zone.llmgateway.infrastructure.gateway;
