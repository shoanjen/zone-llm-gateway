package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.BudgetPageReq;
import com.zone.llmgateway.service.request.BudgetSaveReq;
import com.zone.llmgateway.service.response.BudgetRowRes;
import com.zone.llmgateway.service.response.BudgetStatusSummaryRes;
import com.zone.llmgateway.service.response.PageRes;

/**
 * 预算管控用例（批 3a US3）：设置团队/项目月度预算、三态灯派生、硬停开关、状态汇总。
 */
public interface BudgetAdminService {

    /**
     * 预算列表（含未设预算对象，供管理台直接配置）。
     *
     * @param req 分页/过滤
     * @return 预算行分页（OVER>WATCH>NORMAL、同态成本降序）
     */
    PageRes<BudgetRowRes> page(BudgetPageReq req);

    /**
     * 保存预算配置（null 保持现值；budgetLimit=-1 解限；落库后失效快照缓存）。
     *
     * @param req 目标 + 预算三列
     * @return 保存后回显（含最新状态灯）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 参数非法（BIZ-7008）或越权（BIZ-4003）或目标不存在（BIZ-4004）
     */
    BudgetRowRes save(BudgetSaveReq req);

    /**
     * 总览预算状态汇总（仅设有预算的对象）。
     *
     * @return 触阈/超支计数与概览项
     */
    BudgetStatusSummaryRes status();
}
