package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwApiKeyDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwApiKeyMapper extends BaseMapper<GwApiKeyDO> {
}
