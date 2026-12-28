package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.response.AuditDetailRes;
import com.zone.llmgateway.service.response.AuditRowRes;
import com.zone.llmgateway.service.response.PageRes;

import java.util.List;

/**
 * 审计查询用例（批 4 US2）：PA/RO 筛选分页/明细/CSV 导出行集；无任何改删入口（FR-002 只增不变式的读面）。
 */
public interface AuditQueryService {

    /**
     * 筛选分页：时间倒序 + id 次键；from/to 缺省近 7 天、跨度 ≤92 天（超出 BIZ-4001）、size 钳 100。
     *
     * @param req 筛选参数（全可选）
     * @return 分页结果
     * @throws com.zone.middleware.common.exception.ZoneBusinessException BIZ-4001 时间窗非法
     */
    PageRes<AuditRowRes> page(AuditPageReq req);

    /**
     * 明细全量（summary 全文 + ip/req 要素）。
     *
     * @param id 审计行 id
     * @return 明细
     * @throws com.zone.middleware.common.exception.ZoneBusinessException BIZ-4004 不存在
     */
    AuditDetailRes detail(Long id);

    /**
     * CSV 导出行集（与 page 同筛选同口径；时间窗行数 >5 万拒——防拉全表拖库，BIZ-4001 提示缩范围）。
     *
     * @param req 筛选参数
     * @return 行集（含列表摘要，不含全文）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException BIZ-4001 超护栏
     */
    List<AuditRowRes> exportRows(AuditPageReq req);

    /**
     * CSV 导出（UTF-8 BOM 头 + 表头 + 行集；引号转义；web 只写响应——批 3a 惯例）。
     *
     * @param req 筛选参数
     * @return CSV 字节
     * @throws com.zone.middleware.common.exception.ZoneBusinessException BIZ-4001 超护栏
     */
    byte[] exportCsv(AuditPageReq req);
}
