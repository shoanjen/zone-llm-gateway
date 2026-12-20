package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwIdentitySourceDO;

/**
 * DO ↔ 领域实体转换器：GwIdentitySourceDO ↔ IdentitySource。
 */
public final class GwIdentitySourceTranslator {

    private GwIdentitySourceTranslator() {
    }

    public static IdentitySource toEntity(GwIdentitySourceDO d) {
        if (d == null) return null;
        IdentitySource e = new IdentitySource();
        e.setId(d.getId());
        e.setType(d.getType());
        e.setEnabled(d.getEnabled());
        e.setCredentialCipher(d.getCredentialCipher());
        e.setSyncIntervalMinutes(d.getSyncIntervalMinutes());
        e.setLastSyncAt(d.getLastSyncAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwIdentitySourceDO toDo(IdentitySource e) {
        if (e == null) return null;
        GwIdentitySourceDO d = new GwIdentitySourceDO();
        d.setId(e.getId());
        d.setType(e.getType());
        d.setEnabled(e.getEnabled());
        d.setCredentialCipher(e.getCredentialCipher());
        d.setSyncIntervalMinutes(e.getSyncIntervalMinutes());
        d.setLastSyncAt(e.getLastSyncAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}
