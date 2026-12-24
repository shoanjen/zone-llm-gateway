package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.service.response.AppRes;
import org.springframework.stereotype.Component;

/**
 * App 实体 → AppRes（列表形态带默认链与密钥计数，写形态仅实体字段）。
 */
@Component
public class AppConverter {

    public AppRes toRes(App a, Route defaultRoute, Long keyCount, String teamName) {
        return new AppRes(a.getId(), a.getAppCode(), a.getName(), a.getStatus(), a.getQpmLimit(),
                a.getConcurrencyLimit(), a.getDailyTokenQuota(), a.getMonthlyTokenQuota(), a.getDefaultRouteId(),
                defaultRoute == null ? null : defaultRoute.getAlias(),
                defaultRoute == null ? null : defaultRoute.getName(),
                keyCount, a.getRemark(), a.getTeamId(), teamName,
                a.requiresApprovalForKeyIssue(), a.requiresApprovalForQuotaIncrease());
    }

    public AppRes toRes(App a, Route defaultRoute, Long keyCount) {
        return toRes(a, defaultRoute, keyCount, null);
    }

    public AppRes toRes(App a) {
        return toRes(a, null, null, null);
    }
}
