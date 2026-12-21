package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.llmgateway.service.request.PageReq;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 门户密钥分页请求。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "门户密钥分页请求")
public class PortalKeysPageReq extends PageReq {

    @Schema(description = "密钥名模糊")
    private String keyword;
}
