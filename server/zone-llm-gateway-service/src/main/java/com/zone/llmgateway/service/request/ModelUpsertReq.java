package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道模型创建/更新请求（channelId 创建必填；更新取 id）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "渠道模型创建/更新请求")
public class ModelUpsertReq extends BaseRequest {

    @Schema(description = "模型 id（更新必填）")
    private Long id;
    /**
     * 创建时必填
     */
    @Schema(description = "渠道 id（创建必填）")
    private Long channelId;
    @Schema(description = "上游模型名")
    private String modelName;
    @Schema(description = "能力标签（chat/vision/audio…）")
    private String capability;
    @Schema(description = "上下文长度（tokens）")
    private Integer contextLength;
    @Schema(description = "输入单价（元/百万 tokens）")
    private java.math.BigDecimal priceIn;
    @Schema(description = "输出单价（元/百万 tokens）")
    private java.math.BigDecimal priceOut;
    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
    @Schema(description = "备注")
    private String remark;

    public com.zone.llmgateway.domain.entity.Model toModel() {
        com.zone.llmgateway.domain.entity.Model m = new com.zone.llmgateway.domain.entity.Model();
        m.setModelName(modelName);
        m.setCapability(capability);
        m.setContextLength(contextLength);
        m.setPriceIn(priceIn);
        m.setPriceOut(priceOut);
        m.setStatus(status);
        m.setRemark(remark);
        return m;
    }
}
