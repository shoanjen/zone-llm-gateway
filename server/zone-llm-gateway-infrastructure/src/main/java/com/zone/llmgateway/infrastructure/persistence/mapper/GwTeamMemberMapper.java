package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamMemberDO;
import org.apache.ibatis.annotations.Mapper;

/** 成员-团队关系 Mapper。 */
@Mapper
public interface GwTeamMemberMapper extends BaseMapper<GwTeamMemberDO> {
}
