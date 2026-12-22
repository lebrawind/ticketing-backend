package com.khalouda.hotelhub.model.dto;

import java.time.LocalDateTime;
import java.util.List;

public record SessionResponse(
        Long id,
        Long venueId,
        String title,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String status,
        Integer totalQuota,
        Integer availableQuota,
        List<TicketTypeResponse> ticketTypes
) {
}
