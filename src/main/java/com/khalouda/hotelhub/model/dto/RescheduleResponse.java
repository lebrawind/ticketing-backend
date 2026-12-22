package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;

public record RescheduleResponse(
        Long id,
        Long bookingId,
        Long fromSessionId,
        Long toSessionId,
        BigDecimal fee,
        String status,
        String idempotencyKey
) {
}
