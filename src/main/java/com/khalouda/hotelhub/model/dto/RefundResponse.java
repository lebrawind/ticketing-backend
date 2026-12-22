package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;

public record RefundResponse(
        Long id,
        Long bookingId,
        BigDecimal amount,
        BigDecimal feeAmount,
        String status,
        String idempotencyKey,
        String approvalId
) {
}
