package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AllocationReq;
import com.zone.llmgateway.service.request.KeyStatsPageReq;
import com.zone.llmgateway.service.request.MemberStatsReq;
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
     * 按团队分组统计（批 3a US1）：日账行按 应用→团队 现归属聚合；
     * 平台管理员/只读全量，团队管理员限管辖团队（D9）。
     *
     * @param req 统计区间
     * @return 团队分组行（key=团队名，成本降序）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    List<GroupRowRes> byTeam(RangeReq req);

    /**
     * 按成员分组统计（批 3a US1）：以事件时刻归属成员快照聚合（移交不改历史）；
     * 未归因（快照 0）不出行（并入分摊合计口径）。
     *
     * @param req 区间 + 可选团队过滤
     * @return 成员用量行（成本降序，含占比）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    List<MemberUsageRowRes> byMember(MemberStatsReq req);

    /**
     * 按密钥明细统计（批 3a US1/US4）：服务端分页、成本降序；
     * 携带三限额与今日 tokens（日账口径）；已删除密钥按归属快照回退「已删除密钥 #id」。
     *
     * @param req 区间 + 可选成员/应用过滤 + 分页
     * @return 密钥明细分页
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    PageRes<KeyUsageRowRes> byKey(KeyStatsPageReq req);

    /**
     * 成本分摊视图（批 3a US2 FR-004）：按 TEAM/APP/MEMBER 维度聚合，
     * 未归因桶=归属成员快照缺失行（仅平台管理员/只读出明细行，团队管理员并入合计，D9）；
     * 合计=行+未归因，行合计与平台总账在四舍五入容差内一致（SC-002）。
     *
     * @param req 区间 + 分组维度
     * @return 分摊行、未归因桶（可空）与合计
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    AllocationRes allocation(AllocationReq req);

    /**
     * 分摊 CSV 导出（批 3a US2）：行集/金额与页面完全一致，含未归因（按角色）与合计行。
     *
     * @param req 区间 + 分组维度（POJO 绑定自查询串）
     * @return CSV 文本（BOM 前缀）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 日期格式非法（PARAM_INVALID/BIZ-4001）
     */
    String exportAllocationCsv(AllocationReq req);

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
