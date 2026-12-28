package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RefundAdminRow(
        Long id,
        Long bookingId,
        BigDecimal amount,
        BigDecimal feeAmount,
        String reason,
        String status,
        String idempotencyKey,
        String approvalId,
        LocalDateTime createdAt
) {
}