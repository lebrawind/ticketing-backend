package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TicketTypeResponse(
        Long id,
        Long sessionId,
        String name,
        BigDecimal price,
        Integer quota,
        Integer remaining,
        LocalDateTime saleStart,
        LocalDateTime saleEnd,
        String status
) {
}
