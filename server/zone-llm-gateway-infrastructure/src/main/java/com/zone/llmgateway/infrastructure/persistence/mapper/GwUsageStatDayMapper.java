package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

/**
 * GwUsageStatDayDO Mapper（MyBatis-Plus）。
 */
@Mapper
public interface GwUsageStatDayMapper extends BaseMapper<GwUsageStatDayDO> {

    /**
     * 组织范围成本合计（预算月成本，DB 端 SUM）。
     *
     * @param appIds 应用 id 集合（调用方保证非空）
     * @param start 起始日（含）
     * @param end 结束日（含）
     * @return SUM(cost)，无行 null
     */
    @Select("<script>"
            + "SELECT COALESCE(SUM(cost), 0) FROM gw_usage_stat_day"
            + " WHERE stat_date BETWEEN #{start} AND #{end}"
            + " AND app_id IN <foreach collection='appIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    BigDecimal sumCostByAppIds(@Param("appIds") Collection<Long> appIds,
                               @Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 单密钥当日 token 合计。
     *
     * @param keyId 密钥 id
     * @param date 统计日
     * @return SUM(total_tokens)，无行 null
     */
    @Select("SELECT COALESCE(SUM(total_tokens), 0) FROM gw_usage_stat_day WHERE key_id = #{keyId} AND stat_date = #{date}")
    Long sumTotalTokensByKey(@Param("keyId") long keyId, @Param("date") LocalDate date);
}
