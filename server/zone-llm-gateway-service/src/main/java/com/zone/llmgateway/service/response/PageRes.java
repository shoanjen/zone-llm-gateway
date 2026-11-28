package com.zone.llmgateway.service.response;

import java.util.List;

/**
 * 分页返回体（应用层契约；JSON 形状 records/total 与既有前端契约一致）。
 */
public record PageRes<T>(List<T> records, long total) {
}
