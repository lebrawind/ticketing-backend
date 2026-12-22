package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        Long userId,
        Long sessionId,
        Long ticketTypeId,
        Long seatId,
        Integer quantity,
        BigDecimal amount,
        String status,
        LocalDateTime expireAt
) {
}
