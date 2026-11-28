package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上游厂商（渠道表单下拉数据源；adapter 决定流量分发的适配器类型）。
 */
@Data
@TableName("gw_provider")
public class GwProviderDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 厂商编码（渠道 provider 引用）
     */
    private String code;
    /**
     * 显示名（下拉展示中文）
     */
    private String displayName;
    /**
     * 适配器类型：zhipu/deepseek/siliconflow/openai_compat/mock
     */
    private String adapter;
    /**
     * 默认 base_url 占位（mock 为空）
     */
    private String baseUrl;
    /**
     * 默认凭据环境变量名占位（mock 为空）
     */
    private String envKey;
    /**
     * 1启用 0禁用（停用后渠道表单下拉不展示）
     */
    private Integer status;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
