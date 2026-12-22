package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TicketTypeRequest(
        String name,
        BigDecimal price,
        Integer quota,
        LocalDateTime saleStart,
        LocalDateTime saleEnd
) {
}
