package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwRequestLogDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwRequestLogMapper extends BaseMapper<GwRequestLogDO> {
}
