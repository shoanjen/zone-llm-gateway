package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.request.TrendReq;
import com.zone.llmgateway.service.response.*;

import java.util.List;

/**
 * StatsService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface StatsService {

    /**
     * 配额用量：各应用日/月已用 tokens（控制台进度条与告警消费）。
     *
     * @return 按应用的用量对照列表
     */
    List<QuotaAppRes> quotaUsage();

    /**
     * 今日总览：调用量/成功率/tokens/成本四项当日汇总。
     *
     * @return 总览指标
     */
    StatsOverviewRes overview();

    /**
     * 调用趋势：近 N 日按日聚合的调用量/tokens/成本/错误数。
     *
     * @param req 统计天数（缺省 7）
     * @return 逐日趋势点
     * @throws com.zone.middleware.common.exception.ZoneBusinessException days 非法（PARAM_INVALID/BIZ-4001）
     */
    List<TrendPointRes> trend(TrendReq req);

    /**
     * 按应用分组统计：区间内调用量/成功率/tokens/成本。
     *
     * @param req 统计区间（from/to，缺省月初起）
     * @return 分组明细行
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    List<GroupRowRes> byApp(RangeReq req);

    /**
     * 按模型（路由别名）分组统计：区间内调用量/成功率/tokens/成本。
     *
     * @param req 统计区间
     * @return 分组明细行
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    List<GroupRowRes> byModel(RangeReq req);

    /**
     * 按渠道分组统计：区间内调用量/成功率/tokens/成本；不含没有渠道的行（进入计量前被拒的失败）。
     *
     * @param req 统计区间
     * @return 分组明细行
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    List<GroupRowRes> byChannel(RangeReq req);

    /**
     * 成本核算：按渠道×日期的成本分组（单价取计量事件时刻快照，调价不追溯）。
     *
     * @param req 统计区间
     * @return 成本合计与分组明细
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    GroupedRes cost(RangeReq req);

    /**
     * 成本 CSV 导出（含 BOM 与表头；月初起默认范围；行格式化下沉本服务，web 只写响应）。
     *
     * @param req 统计区间（POJO 绑定自查询串）
     * @return CSV 文本
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    String exportCostCsv(RangeReq req);
}
