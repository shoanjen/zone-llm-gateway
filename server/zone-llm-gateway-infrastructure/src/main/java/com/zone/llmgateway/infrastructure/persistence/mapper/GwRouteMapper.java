package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwRouteDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwRouteMapper extends BaseMapper<GwRouteDO> {
}
