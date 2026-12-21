package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.service.response.SyncRunRes;
import org.springframework.stereotype.Component;

/**
 * SyncRun 实体 → 报告 Res。
 */
@Component
public class SyncRunConverter {

    public SyncRunRes toRes(SyncRun r) {
        return new SyncRunRes(r.getId(), r.getSourceType(), r.getTriggerType(), r.getStatus(),
                orZero(r.getDeptAdded()), orZero(r.getDeptDisabled()), orZero(r.getMemberAdded()),
                orZero(r.getMemberUpdated()), orZero(r.getMemberDisabled()), orZero(r.getKeysDisabled()),
                r.getMessage(),
                r.getStartedAt() == null ? null : r.getStartedAt().toString(),
                r.getFinishedAt() == null ? null : r.getFinishedAt().toString());
    }

    private int orZero(Integer v) {
        return v == null ? 0 : v;
    }

    public java.util.List<SyncRunRes> toResList(java.util.List<SyncRun> records) {
        java.util.List<SyncRunRes> out = new java.util.ArrayList<>();
        for (SyncRun r : records) {
            out.add(toRes(r));
        }
        return out;
    }
}
