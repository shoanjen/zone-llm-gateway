package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 厂商创建/更新请求（apiKey 不映射实体，明文直写根 .env 后丢弃）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "厂商创建/更新请求")
public class ProviderReq extends BaseRequest {

    /**
     * 更新时必填
     */
    @Schema(description = "厂商 id（更新必填）")
    private Long id;
    @Schema(description = "厂商编码")
    private String code;
    @Schema(description = "显示名称")
    private String displayName;
    @Schema(description = "适配器名（zhipu/siliconflow/deepseek/openai_compat/mock）")
    private String adapter;
    @Schema(description = "厂商 BaseURL")
    private String baseUrl;
    @Schema(description = "API Key 环境变量名（根 .env 槽位）")
    private String envKey;
    /**
     * 选填：明文 API Key（直写根 .env，永不入库/日志/审计）
     */
    @Schema(description = "明文 API Key（仅入参，直写根 .env，永不入库/回显）")
    private String apiKey;
    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
    @Schema(description = "备注")
    private String remark;
}
