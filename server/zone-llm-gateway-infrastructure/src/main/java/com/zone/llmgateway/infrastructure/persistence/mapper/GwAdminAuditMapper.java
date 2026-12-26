package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminAuditDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 审计台账 Mapper（批 4）：通用 CRUD 即足（只增写入 + 条件分页 + 批删）。
 */
@Mapper
public interface GwAdminAuditMapper extends BaseMapper<GwAdminAuditDO> {
}
