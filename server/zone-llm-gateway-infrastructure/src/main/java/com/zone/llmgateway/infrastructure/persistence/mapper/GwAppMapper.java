package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwAppDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwAppMapper extends BaseMapper<GwAppDO> {
}
