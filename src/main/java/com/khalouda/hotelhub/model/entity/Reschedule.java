package com.khalouda.hotelhub.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("reschedule")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Reschedule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long bookingId;
    private Long fromSessionId;
    private Long toSessionId;
    private BigDecimal fee;
    private String status;
    private String idempotencyKey;
    private LocalDateTime createdAt;
}
