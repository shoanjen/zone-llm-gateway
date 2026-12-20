package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwSyncRunDO;
import org.apache.ibatis.annotations.Mapper;

/** 通讯录同步历史 Mapper。 */
@Mapper
public interface GwSyncRunMapper extends BaseMapper<GwSyncRunDO> {
}
