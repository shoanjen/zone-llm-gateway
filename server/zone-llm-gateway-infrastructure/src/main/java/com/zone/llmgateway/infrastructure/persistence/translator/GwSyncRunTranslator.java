package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwSyncRunDO;

/**
 * DO ↔ 领域实体转换器：GwSyncRunDO ↔ SyncRun。
 */
public final class GwSyncRunTranslator {

    private GwSyncRunTranslator() {
    }

    public static SyncRun toEntity(GwSyncRunDO d) {
        if (d == null) return null;
        SyncRun e = new SyncRun();
        e.setId(d.getId());
        e.setSourceType(d.getSourceType());
        e.setTriggerType(d.getTriggerType());
        e.setStatus(d.getStatus());
        e.setDeptAdded(d.getDeptAdded());
        e.setDeptDisabled(d.getDeptDisabled());
        e.setMemberAdded(d.getMemberAdded());
        e.setMemberUpdated(d.getMemberUpdated());
        e.setMemberDisabled(d.getMemberDisabled());
        e.setKeysDisabled(d.getKeysDisabled());
        e.setMessage(d.getMessage());
        e.setStartedAt(d.getStartedAt());
        e.setFinishedAt(d.getFinishedAt());
        return e;
    }

    public static GwSyncRunDO toDo(SyncRun e) {
        if (e == null) return null;
        GwSyncRunDO d = new GwSyncRunDO();
        d.setId(e.getId());
        d.setSourceType(e.getSourceType());
        d.setTriggerType(e.getTriggerType());
        d.setStatus(e.getStatus());
        d.setDeptAdded(e.getDeptAdded());
        d.setDeptDisabled(e.getDeptDisabled());
        d.setMemberAdded(e.getMemberAdded());
        d.setMemberUpdated(e.getMemberUpdated());
        d.setMemberDisabled(e.getMemberDisabled());
        d.setKeysDisabled(e.getKeysDisabled());
        d.setMessage(e.getMessage());
        d.setStartedAt(e.getStartedAt());
        d.setFinishedAt(e.getFinishedAt());
        return d;
    }
}
