package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwModelDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwModelDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwModelMapper extends BaseMapper<GwModelDO> {
}
