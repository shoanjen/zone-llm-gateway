package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.ModelRes;
import org.springframework.stereotype.Component;

/**
 * Channel / Model 实体 → 渠道与模型 Res（脱敏与生效状态由用例计算后传入）。
 */
@Component
public class ChannelConverter {

    public ChannelRes toRes(Channel c, String credentialMasked, Integer effectiveStatus, long modelCount) {
        return new ChannelRes(c.getId(), c.getCode(), c.getName(), c.getProvider(), c.getBaseUrl(),
                c.getTimeoutMs(), c.getCredentialMode(), c.getCredentialRef(), credentialMasked,
                effectiveStatus, c.getExtra(), c.getCreatedAt(), c.getUpdatedAt(), modelCount);
    }

    public ModelRes toModelRes(Model m) {
        return new ModelRes(m.getId(), m.getChannelId(), m.getModelName(), m.getCapability(),
                m.getContextLength(), m.getPriceIn(), m.getPriceOut(), m.getStatus(), m.isEnabled(), m.getRemark());
    }
}
