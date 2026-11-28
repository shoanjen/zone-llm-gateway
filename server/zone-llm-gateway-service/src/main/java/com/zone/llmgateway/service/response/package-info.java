/**
 * 接口契约出参（Res）：应用服务返回 Res，禁止 domain 实体越过应用层（模板手册 §5.4）。
 * 字段名即前端 JSON 契约，变更需同步控制台；数据面 /v1 OpenAI 协议负载（JSONObject）与本包无关。
 */
package com.zone.llmgateway.service.response;
