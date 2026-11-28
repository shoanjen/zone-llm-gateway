package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.request.TrendReq;
import com.zone.llmgateway.service.response.*;

import java.util.List;

/**
 * StatsService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface StatsService {

    List<QuotaAppRes> quotaUsage();

    StatsOverviewRes overview();

    List<TrendPointRes> trend(TrendReq req);

    List<GroupRowRes> byApp(RangeReq req);

    List<GroupRowRes> byModel(RangeReq req);

    List<GroupRowRes> byChannel(RangeReq req);

    GroupedRes cost(RangeReq req);

    /**
     * 成本 CSV 导出（含 BOM 与表头；月初起默认范围）。
     */
    String exportCostCsv(RangeReq req);
}
