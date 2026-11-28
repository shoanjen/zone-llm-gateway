package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道模型创建/更新请求（channelId 创建必填；更新取 id）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ModelUpsertReq extends BaseRequest {

    private Long id;
    /**
     * 创建时必填
     */
    private Long channelId;
    private String modelName;
    private String capability;
    private Integer contextLength;
    private java.math.BigDecimal priceIn;
    private java.math.BigDecimal priceOut;
    private Integer status;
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
