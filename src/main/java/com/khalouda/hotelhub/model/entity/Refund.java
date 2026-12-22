package com.khalouda.hotelhub.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.khalouda.hotelhub.model.enums.RefundStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("refund")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Refund {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long bookingId;
    private BigDecimal amount;
    private BigDecimal feeAmount;
    private String reason;
    private RefundStatus status;
    private String idempotencyKey;
    private String approvalId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
