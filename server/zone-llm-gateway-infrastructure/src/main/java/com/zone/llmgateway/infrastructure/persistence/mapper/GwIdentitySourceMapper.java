package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwIdentitySourceDO;
import org.apache.ibatis.annotations.Mapper;

/** 身份源配置 Mapper。 */
@Mapper
public interface GwIdentitySourceMapper extends BaseMapper<GwIdentitySourceDO> {
}
