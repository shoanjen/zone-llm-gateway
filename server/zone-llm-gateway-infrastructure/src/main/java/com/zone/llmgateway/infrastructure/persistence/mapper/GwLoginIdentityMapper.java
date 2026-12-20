package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwLoginIdentityDO;
import org.apache.ibatis.annotations.Mapper;

/** 登录身份 Mapper。 */
@Mapper
public interface GwLoginIdentityMapper extends BaseMapper<GwLoginIdentityDO> {
}
