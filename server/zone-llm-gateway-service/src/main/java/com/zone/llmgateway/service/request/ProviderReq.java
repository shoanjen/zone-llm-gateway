package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 厂商创建/更新请求（apiKey 不映射实体，明文直写根 .env 后丢弃）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ProviderReq extends BaseRequest {

    /**
     * 更新时必填
     */
    private Long id;
    private String code;
    private String displayName;
    private String adapter;
    private String baseUrl;
    private String envKey;
    /**
     * 选填：明文 API Key（直写根 .env，永不入库/日志/审计）
     */
    private String apiKey;
    private Integer status;
    private String remark;
}
