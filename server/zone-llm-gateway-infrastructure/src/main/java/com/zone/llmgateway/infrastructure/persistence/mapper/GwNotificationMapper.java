package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwNotificationDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwNotificationDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwNotificationMapper extends BaseMapper<GwNotificationDO> {
}
