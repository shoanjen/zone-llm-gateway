package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 路由别名（对外模型名）。
 */
@Data
@TableName("gw_route")
public class GwRouteDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String alias;
    /**
     * 路由名称：人类可读显示名，可修改；不参与调用语义（调用仍按 alias 解析）
     */
    private String name;
    private Integer maxFailover;
    private Integer status;
    private String remark;
}
