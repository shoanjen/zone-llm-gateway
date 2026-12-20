package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwMemberDO;
import org.apache.ibatis.annotations.Mapper;

/** 成员 Mapper。 */
@Mapper
public interface GwMemberMapper extends BaseMapper<GwMemberDO> {
}
