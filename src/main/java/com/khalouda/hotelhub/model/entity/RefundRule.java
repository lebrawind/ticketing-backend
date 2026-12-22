package com.khalouda.hotelhub.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@TableName("refund_rule")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RefundRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String scene;
    private Integer hoursBeforeStart;
    private BigDecimal feeRate;
    private BigDecimal minFee;
    private BigDecimal maxFee;
    private Boolean enabled;
    @Version
    private Integer version;
}
