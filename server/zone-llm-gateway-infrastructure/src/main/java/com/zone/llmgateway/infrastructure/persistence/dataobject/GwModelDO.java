package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 渠道模型。
 */
@Data
@TableName("gw_model")
public class GwModelDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long channelId;
    private String modelName;
    /**
     * chat/vision/embedding
     */
    private String capability;
    private Integer contextLength;
    /**
     * 元/百万 tokens
     */
    private BigDecimal priceIn;
    private BigDecimal priceOut;
    private Integer status;
    private String remark;
}
