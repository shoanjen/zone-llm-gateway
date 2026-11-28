package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminUserDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * GwAdminUserDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwAdminUserMapper extends BaseMapper<GwAdminUserDO> {
}
