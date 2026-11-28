package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAuditLogDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwAuditLogDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwAuditLogMapper extends BaseMapper<GwAuditLogDO> {
}
