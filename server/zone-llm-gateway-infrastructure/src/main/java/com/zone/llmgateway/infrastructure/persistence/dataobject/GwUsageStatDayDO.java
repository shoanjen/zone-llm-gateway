package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 日聚合（应用×别名×渠道×日）。
 */
@Data
@TableName("gw_usage_stat_day")
public class GwUsageStatDayDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private LocalDate statDate;
    private Long appId;
    private String alias;
    private Long channelId;
    private Integer requestCount;
    private Integer successCount;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private BigDecimal cost;
    private Integer ttftAvgMs;
    private Integer latencyAvgMs;
}
