package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 日聚合（应用×别名×渠道×密钥×日；批 3a 归因维，uk_stat_day 含 key_id）。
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
    /** 归因密钥 id；0=未归因桶 */
    private Long keyId;
    /** 事件时刻密钥归属成员快照 */
    private Long ownerMemberId;
    private Integer requestCount;
    private Integer successCount;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private BigDecimal cost;
    private Integer ttftAvgMs;
    private Integer latencyAvgMs;
}
