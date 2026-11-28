package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwQuotaCheckpointDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwQuotaCheckpointDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwQuotaCheckpointMapper extends BaseMapper<GwQuotaCheckpointDO> {
}
