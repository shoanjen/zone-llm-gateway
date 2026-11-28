package com.zone.llmgateway.service.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥分页工作台（keyword 匹配名称/掩码前缀/归属人）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class KeyPageReq extends PageReq {

    @NotNull(message = "appId 必填")
    private Long appId;
    private String keyword;
    private Integer status;
}
