package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BookingAdminRow(
        Long id,
        Long userId,
        Long sessionId,
        Long ticketTypeId,
        Long seatId,
        Integer quantity,
        BigDecimal amount,
        String status,
        String idempotencyKey,
        LocalDateTime expireAt,
        LocalDateTime createdAt
) {
}