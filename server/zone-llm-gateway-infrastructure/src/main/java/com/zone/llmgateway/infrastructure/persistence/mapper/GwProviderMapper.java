package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwProviderDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwProviderDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwProviderMapper extends BaseMapper<GwProviderDO> {
}
