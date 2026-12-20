package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamDO;
import org.apache.ibatis.annotations.Mapper;

/** 团队 Mapper。 */
@Mapper
public interface GwTeamMapper extends BaseMapper<GwTeamDO> {
}
